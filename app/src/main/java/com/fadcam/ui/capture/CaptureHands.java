package com.fadcam.ui.capture;

import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.camera2.CaptureRequest;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.VideoCodec;
import com.fadcam.dualcam.DualCameraConfig;
import com.fadcam.media.FilmShape;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Joybot's hands on Capture's camera and its two pages, Camera and Stamp (R-CA1, R-CA4). Each choice is the one the buttons
 * there make, kept where they keep it, so Capture shows it the next moment; a running take is told at once. One call is one
 * Undo. He never turns on what tells where the phone is, or listens: those ticks are the person's.
 * Not on the main thread.
 */
public final class CaptureHands {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private CaptureHands() { }

    /** Why it can't be, in words for the person. */
    public static final class Cannot extends Exception {
        Cannot(@NonNull String why) { super(why); }
    }

    /** Everything a choice here can move; an Undo puts back only what this one moved. */
    private static final String[] KEPT = {
            Constants.PREF_CAMERA_SELECTION, Constants.PREF_DUAL_CAMERA_ENABLED, Constants.PREF_SELECTED_BACK_CAMERA_ID,
            Constants.PREF_SELECTED_PHYSICAL_CAMERA_ID, Constants.PREF_ZOOM_RATIO_FRONT, Constants.PREF_ZOOM_RATIO_BACK,
            Constants.PREF_EXPOSURE_COMPENSATION, Constants.PREF_AE_LOCK, Constants.PREF_AF_MODE,
            Constants.PREF_FRONT_VIDEO_MIRROR_ENABLED, "isPreviewEnabled",
            Constants.PREF_VIDEO_RESOLUTION_WIDTH, Constants.PREF_VIDEO_RESOLUTION_HEIGHT, Constants.PREF_VIDEO_FRAME_RATE_FRONT,
            Constants.PREF_VIDEO_FRAME_RATE_BACK, "bitrate_mode_custom", "bitrate_custom_value",
            SharedPreferencesManager.PREF_VIDEO_ORIENTATION, Constants.PREF_VIDEO_CODEC, "dualcam_two_files",
            Constants.PREF_DUAL_CAMERA_PRIMARY, Constants.PREF_DUAL_CAMERA_PIP_POSITION, Constants.PREF_DUAL_CAMERA_PIP_SIZE,
            Constants.PREF_EMBED_LOCATION_DATA,
            Constants.PREF_WATERMARK_OPTION, Constants.PREF_WATERMARK_CUSTOM_TEXT, Constants.PREF_WATERMARK_TIMEZONE,
            Constants.PREF_WATERMARK_TIMEZONE_FORMAT, Constants.PREF_LOCATION_DATA, Constants.PREF_WATERMARK_LOCATION_FORMAT,
            Constants.PREF_WATERMARK_UPDATE_INTERVAL, Constants.PREF_WATERMARK_UTM, Constants.PREF_WATERMARK_SPEED,
            Constants.PREF_WATERMARK_ALTITUDE, Constants.PREF_WATERMARK_ACCURACY, Constants.PREF_WATERMARK_COMPASS,
            Constants.PREF_WATERMARK_NOISE, Constants.PREF_WATERMARK_WEATHER};

    /**
     * Makes these choices, all or none.
     *
     * @param noun what the Undo names: "zoom", "camera choices"
     * @param want what to change, by the names in {@link #one}; made in this map's order
     * @return what is so now, for the person
     */
    @NonNull
    public static String change(@NonNull Context app, @NonNull String noun, @NonNull LinkedHashMap<String, Object> want) throws Cannot {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(app);
        Map<String, ?> was = p.sharedPreferences.getAll();
        boolean lit = CaptureCamera.torchOn;
        CaptureCamera cam = CaptureCamera.now(app);
        StringBuilder said = new StringBuilder();
        try {
            for (Map.Entry<String, Object> e : want.entrySet()) {
                said.append(said.length() == 0 ? "" : " ").append(one(app, p, cam, e.getKey(), e.getValue()));
            }
        } catch (Cannot e) {
            put(p.sharedPreferences, was, moved(was, p.sharedPreferences.getAll()));
            throw e;
        }
        List<String> moved = moved(was, p.sharedPreferences.getAll());
        tell(app, cam, moved);
        boolean light = CaptureCamera.torchOn != lit;
        if (moved.isEmpty() && !light) return said + " It was so already.";
        AppUndo.did(noun, () -> now(p, moved) + (light ? CaptureCamera.torchOn : ""), () -> {
            CaptureCamera c = CaptureCamera.now(app);
            List<String> back = new ArrayList<>(moved);
            if (c.live() && back.remove(Constants.PREF_CAMERA_SELECTION)) {
                turn(app, CameraType.FRONT.toString().equals(was.get(Constants.PREF_CAMERA_SELECTION)) ? CameraType.FRONT : CameraType.BACK);
            }
            put(p.sharedPreferences, was, back);
            tell(app, c, moved);
            if (light && CaptureCamera.torchOn != lit) onMain(() -> c.torch(app));
            return "The " + noun + (noun.endsWith("s") ? " are" : " is") + " as before.";
        });
        return said.toString();
    }

    private static List<String> moved(Map<String, ?> was, Map<String, ?> now) {
        List<String> l = new ArrayList<>();
        for (String k : KEPT) if (!Objects.equals(was.get(k), now.get(k))) l.add(k);
        return l;
    }

    private static String now(SharedPreferencesManager p, List<String> keys) {
        Map<String, ?> all = p.sharedPreferences.getAll();
        StringBuilder b = new StringBuilder();
        for (String k : keys) b.append(k).append('=').append(all.get(k)).append(';');
        return b.toString();
    }

    private static void put(SharedPreferences p, Map<String, ?> was, List<String> keys) {
        SharedPreferences.Editor e = p.edit();
        for (String k : keys) {
            Object v = was.get(k);
            if (v == null) e.remove(k);
            else if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
            else if (v instanceof Integer) e.putInt(k, (Integer) v);
            else if (v instanceof Long) e.putLong(k, (Long) v);
            else if (v instanceof Float) e.putFloat(k, (Float) v);
            else e.putString(k, String.valueOf(v));
        }
        e.commit();
    }

    /** The recorder, if it has the camera, does what is kept now. */
    private static void tell(Context app, CaptureCamera cam, List<String> moved) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(app);
        onMain(() -> {
            CameraType big = CaptureCamera.big(app);
            boolean other = moved.contains(Constants.PREF_CAMERA_SELECTION);
            if (other || moved.contains(big == CameraType.FRONT ? Constants.PREF_ZOOM_RATIO_FRONT : Constants.PREF_ZOOM_RATIO_BACK)) {
                cam.zoom(app, p.getSpecificZoomRatio(big));
            }
            if (moved.contains(Constants.PREF_EXPOSURE_COMPENSATION)) cam.exposure(app, p.getSavedExposureCompensation());
            if (moved.contains(Constants.PREF_AE_LOCK)) cam.holdLight(app, p.isAeLockedSaved());
            if (moved.contains(Constants.PREF_AF_MODE)) cam.holdFocus(app, p.getSavedAfMode() == CaptureRequest.CONTROL_AF_MODE_OFF);
            if (moved.contains(Constants.PREF_FRONT_VIDEO_MIRROR_ENABLED)) cam.mirror(app, p.isFrontVideoMirrorEnabled());
            if (!cam.live() && cam.previewOnly && (other || moved.contains(Constants.PREF_SELECTED_BACK_CAMERA_ID)
                    || moved.contains(Constants.PREF_SELECTED_PHYSICAL_CAMERA_ID) || moved.contains(Constants.PREF_VIDEO_RESOLUTION_WIDTH)
                    || moved.contains(Constants.PREF_VIDEO_RESOLUTION_HEIGHT) || moved.contains(SharedPreferencesManager.PREF_VIDEO_ORIENTATION)
                    || moved.contains(Constants.PREF_VIDEO_FRAME_RATE_BACK) || moved.contains(Constants.PREF_VIDEO_FRAME_RATE_FRONT)
                    || moved.contains(Constants.PREF_DUAL_CAMERA_PRIMARY))) {
                cam.stopPreview(app);                 // Capture starts it again, on what is chosen now
            }
        });
    }

    /** The other camera in the middle of a take: the recorder keeps the choice itself, once it has turned. */
    private static void turn(Context app, CameraType to) throws Cannot {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(app);
        onMain(() -> Lenses.flip(app, to, true));
        for (int i = 0; i < 40 && p.getCameraSelection() != to; i++) android.os.SystemClock.sleep(100);
        if (p.getCameraSelection() != to) throw new Cannot("The recorder couldn't switch cameras just now.");
    }

    private static void onMain(Runnable r) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            r.run();
            return;
        }
        CountDownLatch done = new CountDownLatch(1);
        MAIN.post(() -> {
            try {
                r.run();
            } finally {
                done.countDown();
            }
        });
        try {
            done.await(20, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ── one choice ──

    private static String one(Context app, SharedPreferencesManager p, CaptureCamera cam, String what, Object v) throws Cannot {
        SharedPreferences.Editor e = p.sharedPreferences.edit();
        boolean on = Boolean.TRUE.equals(v), dual = p.getCameraSelection().isDual();
        FilmChoices film = new FilmChoices(app);
        switch (what) {
            // the camera's own buttons
            case "camera": {
                CameraType t = "both".equals(v) ? CameraType.DUAL_PIP : "front".equals(v) ? CameraType.FRONT : CameraType.BACK;
                if (cam.live() && (dual || t.isDual())) throw busy();
                if (cam.live()) {
                    if (p.getCameraSelection() != t) turn(app, t);
                    return "Filming with the " + v + " camera.";
                }
                if (t.isDual()) {
                    com.fadcam.dualcam.DualCameraCapability can = new com.fadcam.dualcam.DualCameraCapability(app);
                    if (!can.isSupported()) throw new Cannot("This phone can't film with both cameras at once.");
                    p.setSelectedBackCameraId(can.getConcurrentBackCameraId());
                    p.setSelectedPhysicalCameraId(null);
                }
                CaptureCamera.choose(app, t);
                film.settle();
                return t.isDual() ? "Both cameras film together." : "The " + v + " camera.";
            }
            case "lens": {
                if (cam.live()) throw busy();
                LensRule.Kind kind = LensRule.Kind.valueOf(String.valueOf(v));
                StringBuilder there = new StringBuilder();
                for (LensRule.Lens l : LensList.read(app)) {
                    if (!Lenses.canSwitch(l) || l.facing != LensRule.FACING_BACK) continue;
                    if (l.kind != kind) {
                        there.append(there.length() == 0 ? "" : ", ").append(lens(l.kind));
                        continue;
                    }
                    if (p.getCameraSelection() != CameraType.BACK) CaptureCamera.choose(app, CameraType.BACK);
                    p.setSelectedPhysicalCameraId(LensOpen.physicalIdFor(l));
                    p.setSelectedBackCameraId(LensOpen.backIdFor(l));
                    film.settle();
                    return "The " + lens(kind) + " lens.";
                }
                throw new Cannot("This phone has no " + lens(kind) + " lens to film with." + (there.length() == 0 ? "" : " It has: " + there + "."));
            }
            case "zoom": {
                if (dual && !CaptureCamera.canZoomBoth()) throw new Cannot("With both cameras this phone can't zoom.");
                float[] can = CaptureCamera.zoomRange(app);
                float z = ((Number) v).floatValue();
                if (z < can[0] - 0.05f || z > can[1] + 0.05f) throw new Cannot("This camera zooms from " + n(can[0]) + "× to " + n(can[1]) + "×.");
                p.setSpecificZoomRatio(CaptureCamera.big(app), z);
                return "Zoom " + n(z) + "×.";
            }
            case "brightness": {
                float step = CaptureCamera.exposureStep(app);
                int[] can = CaptureCamera.exposureRange(app);
                int ev = Math.round(((Number) v).floatValue() / step);
                if (ev < can[0] || ev > can[1]) throw new Cannot("This camera goes from " + n(can[0] * step) + " to +" + n(can[1] * step) + ".");
                p.setSavedExposureCompensation(ev);
                return ev == 0 ? "Brightness by itself." : "Brightness " + (ev > 0 ? "+" : "") + n(ev * step) + ".";
            }
            case "hold_focus":
                p.setSavedAfMode(on ? CaptureRequest.CONTROL_AF_MODE_OFF : CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
                return on ? "The focus stays where it is." : "The focus follows by itself.";
            case "hold_brightness":
                p.setSavedAeLock(on);
                return on ? "The brightness stays as it is." : "The brightness follows by itself.";
            case "mirror":
                e.putBoolean(Constants.PREF_FRONT_VIDEO_MIRROR_ENABLED, on).commit();
                return on ? "The front camera films as in a mirror." : "The front camera films you as others see you.";
            case "picture":
                if (cam.live()) throw new Cannot("While it records, the eye button in Capture hides and shows the picture.");
                e.putBoolean("isPreviewEnabled", on).commit();
                return on ? "The picture shows." : "The picture is hidden; it films all the same.";
            case "light":
                if (on && !CaptureCamera.hasFlash(app)) throw new Cannot("This phone has no light beside its camera.");
                if (CaptureCamera.torchOn != on) onMain(() -> cam.torch(app));
                if (CaptureCamera.torchOn != on) throw new Cannot("The light didn't answer.");
                return on ? "The light is on." : "The light is off.";

            // the Camera page
            case "shape": {
                if (cam.live()) throw busy();
                FilmShape.Shape s = FilmShape.Shape.valueOf(String.valueOf(v));
                List<FilmShape.Shape> can = film.shapes();
                if (!can.contains(s)) throw new Cannot("This camera can't film that shape. It has: " + low(can) + ".");
                film.shape(s);
                film.settle();
                return "Shape: " + s.name().toLowerCase(Locale.ROOT) + ".";
            }
            case "quality": {
                if (cam.live()) throw busy();
                int side = ((Number) v).intValue();
                StringBuilder there = new StringBuilder();
                for (int[] s : film.qualities()) {
                    int is = Math.min(s[0], s[1]);
                    if (is == side) {
                        film.size(s);
                        film.settle();
                        return "Quality: " + (side == 2160 ? "4K" : side + "p") + " at " + film.rate() + ".";
                    }
                    if (!there.toString().contains(is + "p")) there.append(there.length() == 0 ? "" : ", ").append(is).append('p');
                }
                throw new Cannot("This camera can't film " + (side == 2160 ? "4K" : side + "p") + " in this shape. It has: " + there + ".");
            }
            case "rate": {
                if (cam.live()) throw busy();
                int r = ((Number) v).intValue();
                List<Integer> can = film.rates();
                if (!can.contains(r)) throw new Cannot("At this quality it films " + can.toString().replaceAll("[\\[\\]]", "") + " pictures a second.");
                p.setSpecificVideoFrameRate(CaptureCamera.big(app), r);
                return r + " pictures a second.";
            }
            case "detail": {
                if (cam.live()) throw busy();
                int mb = ((Number) v).intValue();
                e.putBoolean("bitrate_mode_custom", mb > 0);
                if (mb > 0) e.putInt("bitrate_custom_value", mb * 1000);
                e.commit();
                return mb == 0 ? "Detail by itself." : "Detail: " + mb + " Mbps.";
            }
            case "way":
                if (cam.live()) throw busy();
                p.setVideoOrientation("upright".equals(v) ? SharedPreferencesManager.ORIENTATION_PORTRAIT : SharedPreferencesManager.ORIENTATION_LANDSCAPE);
                return "Films " + v + ".";
            case "file": {
                if (cam.live()) throw busy();
                VideoCodec c = "smaller".equals(v) ? VideoCodec.HEVC : VideoCodec.AVC;
                if (!film.codecs().contains(c)) throw new Cannot("This phone can't write that kind of film.");
                e.putString(Constants.PREF_VIDEO_CODEC, c.toString()).commit();
                film.settle();
                return c == VideoCodec.HEVC ? "Smaller files." : "Files that play anywhere.";
            }
            case "two_files":
                if (cam.live()) throw busy();
                p.setDualTwoFiles(on);
                return on ? "With both cameras: two films." : "With both cameras: one film.";
            case "big":
                if (cam.live()) throw new Cannot("While it records, a tap on the small picture swaps the two.");
                p.saveDualCameraConfig(new DualCameraConfig.Builder(p.getDualCameraConfig()).primaryCamera(
                        DualCameraConfig.PrimaryCamera.valueOf(String.valueOf(v))).build());
                return "With both cameras the " + String.valueOf(v).toLowerCase(Locale.ROOT) + " one is big.";
            case "small_place":
                p.saveDualCameraConfig(new DualCameraConfig.Builder(p.getDualCameraConfig()).pipPosition(
                        DualCameraConfig.PipPosition.valueOf(String.valueOf(v))).build());
                onMain(() -> cam.placed(app));
                return "The small picture is " + String.valueOf(v).toLowerCase(Locale.ROOT).replace('_', ' ') + ".";
            case "small_size":
                p.saveDualCameraConfig(new DualCameraConfig.Builder(p.getDualCameraConfig()).pipSize(
                        DualCameraConfig.PipSize.valueOf(String.valueOf(v))).build());
                onMain(() -> cam.placed(app));
                return "The small picture is " + String.valueOf(v).toLowerCase(Locale.ROOT) + ".";
            case "place_in_file":
                mine(on, p.isLocationEmbeddingEnabled(), "the place in the file", "Camera");
                p.setLocationEmbeddingEnabled(on);
                return "The place isn't kept in the file.";

            // the Stamp page
            case "stamp":
                e.putString(Constants.PREF_WATERMARK_OPTION, String.valueOf(v)).commit();
                return "no_watermark".equals(v) ? "No stamp on the film." : "The stamp shows " + ("timestamp".equals(v) ? "the date and time"
                        : "badge_fadcam".equals(v) ? "the app's name" : "the date, the time and the app's name") + ".";
            case "words":
                p.setWatermarkCustomText(String.valueOf(v).trim());
                return String.valueOf(v).trim().isEmpty() ? "No words of your own on the stamp." : "The stamp says “" + String.valueOf(v).trim() + "”.";
            case "zone":
                p.setTimezoneEnabled(!"off".equals(v));
                if (!"off".equals(v)) p.setTimezoneFormat("name".equals(v) ? "gmt_name" : "gmt_only");
                return "off".equals(v) ? "No time zone." : "The time zone shows.";
            case "compass":
                p.setCompassEnabled(on);
                return on ? "The compass shows." : "No compass.";
            case "where":
                mine(!"off".equals(v), p.isLocalisationEnabled(), "the place", "Stamp");
                if ("off".equals(v)) p.setLocationEnabled(false);
                else p.setWatermarkLocationFormat("address".equals(v) ? "address" : "coordinates");
                return "off".equals(v) ? "The place isn't written." : "address".equals(v) ? "The place shows as an address." : "The place shows as numbers.";
            case "every":
                p.setWatermarkUpdateInterval(((Number) v).longValue() * 1000);
                return "The place is read again every " + ((Number) v).longValue() + " s.";
            case "utm":
                mine(on, p.isUtmEnabled(), "the map grid", "Stamp");
                p.setUtmEnabled(on);
                return "No map grid.";
            case "speed":
                mine(on, p.isSpeedEnabled(), "the speed", "Stamp");
                p.setSpeedEnabled(on);
                return "No speed.";
            case "height":
                mine(on, p.isAltitudeEnabled(), "the height", "Stamp");
                p.setAltitudeEnabled(on);
                return "No height.";
            case "accuracy":
                mine(on, p.isAccuracyEnabled(), "how sure the place is", "Stamp");
                p.setAccuracyEnabled(on);
                return "How sure the place is isn't written.";
            case "noise":
                mine(on, p.isNoiseEnabled(), "the loudness, which listens with the microphone,", "Stamp");
                p.setNoiseEnabled(on);
                return "No loudness.";
            case "weather":
                mine(on, p.isWeatherEnabled(), "the weather, which asks the internet,", "Stamp");
                p.setWeatherEnabled(on);
                return "No weather.";
            default:
                throw new Cannot("There's no such choice in Capture.");
        }
    }

    /** Knowing where the phone is, listening and asking the internet start with the person's own tap. */
    private static void mine(boolean on, boolean already, String what, String page) throws Cannot {
        if (on && !already) throw new Cannot("Only you turn on " + what + ": it's a tick on Capture's " + page + " page.");
    }

    private static Cannot busy() {
        return new Cannot("It's recording: that can change when the recording has stopped.");
    }

    private static String lens(LensRule.Kind k) {
        return k == LensRule.Kind.ULTRA ? "ultra-wide" : k == LensRule.Kind.TELE ? "tele" : "main";
    }

    private static String low(List<?> l) {
        return l.toString().toLowerCase(Locale.ROOT).replaceAll("[\\[\\]]", "");
    }

    private static String n(float v) {
        return String.format(Locale.US, "%.1f", v).replace(".0", "");
    }

    // ── as it stands ──

    /** What Capture is set to, in a few lines, for him to read. */
    @NonNull
    public static String describe(@NonNull Context app) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(app);
        FilmChoices film = new FilmChoices(app);
        CameraType t = p.getCameraSelection();
        float step = CaptureCamera.exposureStep(app);
        StringBuilder b = new StringBuilder("Camera: ").append(t.isDual() ? "both, " + (p.isDualFrontMain() ? "front" : "back") + " one big, "
                + (p.isDualTwoFiles() ? "two films" : "one film") : t == CameraType.FRONT ? "front" : "back");
        b.append("\nZoom ").append(n(p.getSpecificZoomRatio(CaptureCamera.big(app)))).append("×, brightness ")
                .append(n(p.getSavedExposureCompensation() * step)).append(", focus ")
                .append(p.getSavedAfMode() == CaptureRequest.CONTROL_AF_MODE_OFF ? "held" : "by itself").append(", brightness ")
                .append(p.isAeLockedSaved() ? "held" : "by itself").append(", front camera ").append(p.isFrontVideoMirrorEnabled() ? "mirrored" : "not mirrored")
                .append(", picture ").append(Boolean.TRUE.equals(p.isPreviewEnabled()) ? "shown" : "hidden").append(", light ").append(CaptureCamera.torchOn ? "on" : "off");
        b.append("\nFilm: ").append(film.side()).append("p, ").append(film.rate()).append(" a second, shape ").append(film.shape() == null ? "its own" : low(java.util.Collections.singletonList(film.shape())))
                .append(", ").append(film.upright() ? "upright" : "sideways").append(", ").append(film.codec() == VideoCodec.HEVC ? "smaller files" : "plays anywhere");
        b.append("\nStamp: ").append(p.getWatermarkOption()).append(p.getWatermarkCustomText().isEmpty() ? "" : ", words “" + p.getWatermarkCustomText() + "”");
        Object[][] ticks = {{"time zone", p.isTimezoneEnabled()}, {"place", p.isLocalisationEnabled()}, {"map grid", p.isUtmEnabled()}, {"speed", p.isSpeedEnabled()},
                {"height", p.isAltitudeEnabled()}, {"accuracy", p.isAccuracyEnabled()}, {"compass", p.isCompassEnabled()}, {"loudness", p.isNoiseEnabled()},
                {"weather", p.isWeatherEnabled()}, {"place in the file", p.isLocationEmbeddingEnabled()}};
        for (Object[] k : ticks) if ((Boolean) k[1]) b.append(", ").append(k[0]);
        return b.toString();
    }

    /** The voice recorder shows the next time Capture opens (Joybot started it); not while something is filmed. */
    static void show(@NonNull Context app, @NonNull CaptureRule.Mode m) {
        SharedPreferencesManager.getInstance(app).sharedPreferences.edit().putString(CaptureFragment.PREF_MODE, m.key).commit();
    }

    // ── the voice recorder (R-CA2) ──

    /**
     * start: a new recording; go_on: more on the end of the last one, or after a pause; pause; stop; mark: a bookmark, here.
     * The caller has checked that the person asked for the microphone.
     */
    @NonNull
    public static String voice(@NonNull Context app, @NonNull String step, @Nullable String name) throws Cannot {
        String[] said = {null, null};
        onMain(() -> voiceNow(app, step, name, said));
        if (said[1] != null) throw new Cannot(said[1]);
        if (said[0] == null) throw new Cannot("The voice recorder didn't answer.");
        return said[0];
    }

    /** {@code said}: {what was done, why not}. */
    private static void voiceNow(Context app, String step, String name, String[] said) {
        com.fadcam.ui.capture.voice.VoiceEngine v = com.fadcam.ui.capture.voice.VoiceEngine.get(app);
        String no = null, ok = null;
        switch (step) {
            case "start":
            case "go_on":
                if (v.isRecording()) no = "It's recording already.";
                else if ("start".equals(step) && v.isPaused()) no = "A recording is paused. Shall it go on, or stop first?";
                else {
                    if ("start".equals(step)) v.newRecording();
                    if (!v.record()) no = "The microphone wouldn't start. Something else may be using it.";
                    else {
                        ok = "The voice recorder is recording.";
                        show(app, CaptureRule.Mode.AUDIO);
                    }
                }
                break;
            case "pause":
                if (!v.isRecording()) no = "The voice recorder isn't recording.";
                else {
                    v.pause();
                    ok = "Paused at " + CaptureRule.clock(v.takeMs()) + ".";
                }
                break;
            case "stop":
                if (!v.isActive()) no = "The voice recorder isn't recording.";
                else {
                    v.stop();
                    ok = "Stopped: " + CaptureRule.clock(v.takeMs()) + " long. It's in Capture under Audio, and in the Library.";
                }
                break;
            case "mark": {
                if (!v.isActive()) {
                    no = "The voice recorder isn't recording.";
                    break;
                }
                long at = v.hereMs(), id = v.dropBookmark();
                if (id < 0) {
                    no = "There's no recording to mark.";
                    break;
                }
                if (name != null && !name.trim().isEmpty()) v.rename(id, name.trim());
                ok = "Marked at " + CaptureRule.clock(at) + (name == null || name.trim().isEmpty() ? "." : ": “" + name.trim() + "”.");
                Object take = v.recording();
                AppUndo.did(name == null || name.trim().isEmpty() ? "bookmark" : "bookmark “" + name.trim() + "”", null, () -> {
                    boolean[] gone = {false};
                    onMain(() -> {
                        if (v.recording() != take || v.bookmarks().byId(id) == null) return;
                        v.remove(id);
                        gone[0] = true;
                    });
                    if (!gone[0]) throw new Cannot("That bookmark isn't there any more.");
                    return "The bookmark is gone.";
                });
                break;
            }
            default:
                ok = v.isRecording() ? "The voice recorder is recording: " + CaptureRule.clock(v.takeMs()) + "." : v.isPaused()
                        ? "The voice recorder is paused at " + CaptureRule.clock(v.takeMs()) + "." : "The voice recorder isn't recording.";
        }
        said[no == null ? 0 : 1] = no == null ? ok : no;
    }
}
