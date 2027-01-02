package com.fadcam.ui.capture;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.util.Size;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.VideoCodec;
import com.fadcam.dualcam.DualCameraConfig;
import com.fadcam.media.FilmShape;
import com.fadcam.ui.BaseFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.VideoSettingsFragment;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.livepage.LivePage;
import com.fadcam.ui.livepage.LivePage.Body;
import com.fadcam.ui.livepage.LivePage.Choice;
import com.fadcam.ui.livepage.NewFileChoice;
import com.fadcam.ui.picker.NumberInputBottomSheetFragment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

/**
 * "Camera and video": the live picture on top is what the next take films, in its shape, way up, lens, zoom and stamp,
 * and with both cameras when both are chosen; the choices under it change it as they are tapped ({@link FilmStage} keeps
 * the picture, {@link FilmChoices} knows what this phone can film, {@link LivePage} is the page).
 */
public class CameraPageFragment extends BaseFragment implements FilmStage.Host {

    private static final int[] DETAILS = {0, 8, 16, 30, 50};
    private static final String ASK_DETAIL = "camera_page_detail";
    private static final String OPEN_BOTH = "open_both";
    /** The small picture's distance from the film's edge goes from 0 to this, as it always has. */
    private static final int MOST_SPACE = 48;

    /** The page with "Both cameras" open: where the small picture's place, size and edges are set. */
    @NonNull public static CameraPageFragment both() {
        CameraPageFragment f = new CameraPageFragment();
        Bundle b = new Bundle();
        b.putBoolean(OPEN_BOTH, true);
        f.setArguments(b);
        return f;
    }

    private SharedPreferencesManager prefs;
    private FilmChoices film;
    private FilmStage stage;
    private LivePage page;
    private NewFileChoice newFile;

    private final ActivityResultLauncher<String> cameraAsk = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) LivePage.appSettings(requireContext());
                if (stage != null) stage.changed();
            });
    private final ActivityResultLauncher<String> placeAsk = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) savePlace(true);
                else if (getContext() != null) JoyToast.warn(requireContext(), R.string.camera_page_place_refused, JoyToast.LENGTH_LONG).show();
                if (page != null) page.refresh();
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        prefs = SharedPreferencesManager.getInstance(c);
        film = new FilmChoices(c);
        page = new LivePage(c, getString(R.string.camera_page_title), () -> OverlayNavUtil.dismiss(requireActivity()));
        page.setId(R.id.camera_page);
        stage = new FilmStage(c, page.stage, film, this, false);
        newFile = new NewFileChoice(this, () -> page.refresh());
        choices(c);
        return page;
    }

    @Override public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        super.onViewCreated(v, state);
        getParentFragmentManager().setFragmentResultListener(ASK_DETAIL, getViewLifecycleOwner(),
                (k, b) -> detail(b.getInt(NumberInputBottomSheetFragment.RESULT_NUMBER)));
        newFile.listen();
        changed();
    }

    @Override public void onResume() {
        super.onResume();
        stage.show(true);
        page.refresh();         // the old page or Joybot may have changed something
    }

    @Override public void onPause() {
        stage.show(false);
        super.onPause();
    }

    /** A choice was made. */
    private void changed() {
        film.settle();
        stage.changed();
        page.refresh();
    }

    @Override public void onPicked() {
        film.settle();
        page.refresh();
    }

    @Override public void onAllow() {
        cameraAsk.launch(Manifest.permission.CAMERA);
    }

    // ── the choices ─────────────────────────────────────────────────────────

    private void choices(Context c) {
        Choice quality = new Choice("hd", getString(R.string.camera_page_quality), () -> name(film.film()), this::quality)
                .id(R.id.camera_page_quality);
        page.tiles(new int[]{3, 2},
                quality,
                new Choice("speed", getString(R.string.camera_page_rate), () -> String.valueOf(film.rate()), this::rate)
                        .id(R.id.camera_page_rate),
                new Choice("tune", getString(R.string.camera_page_detail), () -> custom()
                        ? getString(R.string.camera_page_mbps, prefs.getCurrentBitrate() / 1_000_000)
                        : getString(R.string.camera_page_auto), this::details).id(R.id.camera_page_detail),
                new Choice("aspect_ratio", getString(R.string.camera_page_shape), () -> name(film.shape()), this::shape)
                        .id(R.id.camera_page_shape),
                new Choice("screen_rotation", getString(R.string.camera_page_way), () -> getString(FilmWay.follows(prefs) ? R.string.camera_page_follows
                        : film.upright() ? R.string.camera_page_upright : R.string.camera_page_sideways), this::way).id(R.id.camera_page_way));
        page.section(getString(R.string.camera_page_more));
        page.row(new Choice("directions_run", getString(R.string.capture_trigger_title), () -> getString(CaptureWhen.NAMES[CaptureWhen.of(prefs).ordinal()]), this::starts)
                .id(R.id.camera_page_when).cannot(() -> prefs.getCameraSelection().isDual() ? getString(R.string.capture_trigger_not_both) : null));
        Choice both = new Choice("picture_in_picture_alt", getString(R.string.camera_page_both), () -> getString(prefs.isDualTwoFiles()
                ? R.string.dual_files_two : R.string.camera_page_one_film), this::both).id(R.id.camera_page_both)
                .shown(() -> prefs.getCameraSelection().isDual());
        page.row(both);
        page.row(new Choice("zoom_in", getString(R.string.camera_page_zoom), () -> times(zoomNow()), this::zoom)
                .id(R.id.camera_page_zoom)
                .cannot(() -> prefs.getCameraSelection().isDual() && !CaptureCamera.canZoomBoth()
                        ? getString(R.string.camera_page_zoom_not_both) : null));
        page.row(newFile.row()
                .cannot(() -> prefs.getCameraSelection().isDual() ? getString(R.string.camera_page_split_not_both) : null));
        page.row(new Choice("movie", getString(R.string.camera_page_type), () -> getString(film.codec() == VideoCodec.HEVC
                ? R.string.camera_page_smaller : R.string.camera_page_anywhere), this::type).id(R.id.camera_page_type));
        page.row(Choice.tick("place", getString(R.string.camera_page_place), "", prefs::isLocationEmbeddingEnabled, this::tickPlace)
                .id(R.id.camera_page_place)
                .cannot(() -> prefs.getCameraSelection().isDual() ? getString(R.string.camera_page_place_not_both) : null));
        page.row(com.fadcam.ui.livepage.LongTakes.row(c));
        page.foot(SheetKit.pillButton(c, getString(R.string.camera_page_old), false,
                v -> OverlayNavUtil.show(requireActivity(), new VideoSettingsFragment(), "VideoSettingsFragment")));
        boolean toBoth = getArguments() != null && getArguments().getBoolean(OPEN_BOTH) && prefs.getCameraSelection().isDual();
        page.open(toBoth ? both : quality);
        if (toBoth) page.bring(R.id.camera_page_both);
    }

    private void quality(Body b) {
        List<int[]> can = film.qualities();
        List<String> words = new ArrayList<>();
        int at = -1;
        Size now = film.film();
        for (int i = 0; i < can.size(); i++) {
            int[] s = can.get(i);
            words.add(name(new Size(s[0], s[1])));
            if (s[0] == now.getWidth() && s[1] == now.getHeight()) at = i;
        }
        b.chips(words, at, i -> {
            film.size(can.get(i));
            changed();
        });
        int[] seen = FilmShape.watched(now.getWidth(), now.getHeight(), film.upright());
        int side = film.side();
        b.say(getString(side >= 2160 ? R.string.camera_page_quality_4k : side >= 1440 ? R.string.camera_page_quality_2k
                : side >= 1080 ? R.string.camera_page_quality_fhd : side >= 720 ? R.string.camera_page_quality_hd
                : R.string.camera_page_quality_sd, seen[0], seen[1]));
    }

    /** Right away, or when something moves or is heard. */
    private void starts(Body b) {
        List<String> words = new ArrayList<>();
        for (int w : CaptureWhen.NAMES) words.add(getString(w));
        int now = CaptureWhen.of(prefs).ordinal();
        b.chips(words, now, i -> {
            CaptureWhen.save(prefs, com.fadcam.motion.domain.trigger.CaptureTrigger.values()[i]);
            changed();
        });
        b.say(getString(CaptureWhen.HINTS[now]));
    }

    private void rate(Body b) {
        List<Integer> can = film.rates();
        List<String> words = new ArrayList<>();
        for (int r : can) words.add(String.valueOf(r));
        int now = film.rate();
        b.chips(words, can.indexOf(now), i -> {
            prefs.setSpecificVideoFrameRate(CaptureCamera.big(b.context()), can.get(i));
            changed();
        });
        b.say(getString(prefs.getCameraSelection().isDual() ? R.string.camera_page_rate_both : now >= 90 ? R.string.camera_page_rate_slow
                : now >= 60 ? R.string.camera_page_rate_60 : now >= 30 ? R.string.camera_page_rate_30 : R.string.camera_page_rate_24));
    }

    private boolean custom() {
        return prefs.sharedPreferences.getBoolean("bitrate_mode_custom", false);
    }

    private void details(Body b) {
        int now = custom() ? prefs.getCurrentBitrate() / 1_000_000 : 0;
        b.numbers(DETAILS, now, mb -> mb == 0 ? getString(R.string.camera_page_auto) : getString(R.string.camera_page_mbps, mb),
                this::detail, () -> number(R.string.camera_page_detail_title, 1, 200, Math.max(1, prefs.getCurrentBitrate() / 1_000_000),
                        "1 - 200 Mbps", 3, 100, ASK_DETAIL));
        b.say(now == 0 ? getString(R.string.camera_page_detail_auto, prefs.getCurrentBitrate() / 1_000_000f)
                : getString(R.string.camera_page_detail_own));
    }

    private void detail(int mbps) {
        prefs.sharedPreferences.edit().putBoolean("bitrate_mode_custom", mbps > 0).apply();
        if (mbps > 0) prefs.sharedPreferences.edit().putInt("bitrate_custom_value", mbps * 1000).apply();
        changed();
    }

    private void shape(Body b) {
        List<FilmShape.Shape> can = film.shapes();
        List<String> words = new ArrayList<>();
        for (FilmShape.Shape s : can) words.add(name(s));
        b.chips(words, can.indexOf(film.shape()), i -> {
            film.shape(can.get(i));
            changed();
        });
        FilmShape.Shape s = film.shape();
        String what = getString(s == FilmShape.Shape.WIDE ? R.string.camera_page_shape_wide
                : s == FilmShape.Shape.CLASSIC ? R.string.camera_page_shape_classic
                : s == FilmShape.Shape.SQUARE ? R.string.camera_page_shape_square
                : s == FilmShape.Shape.FULL ? R.string.camera_page_shape_full : R.string.camera_page_shape_odd);
        float kept = film.kept();
        b.say(what + " " + (kept >= 1f ? getString(R.string.camera_page_whole)
                : getString(film.showsAll() ? R.string.camera_page_cut : R.string.camera_page_cut_both, Math.round(kept * 100))));
    }

    private void way(Body b) {
        boolean follows = FilmWay.follows(prefs);
        b.chips(Arrays.asList(getString(R.string.camera_page_follows), getString(R.string.camera_page_upright), getString(R.string.camera_page_sideways)),
                follows ? 0 : film.upright() ? 1 : 2, i -> {
                    if (i == 0) FilmWay.follow(requireContext(), prefs);
                    else prefs.setVideoOrientation(i == 1 ? SharedPreferencesManager.ORIENTATION_PORTRAIT
                            : SharedPreferencesManager.ORIENTATION_LANDSCAPE);
                    changed();
                });
        b.say(getString(follows ? R.string.camera_page_follows_hint : film.upright() ? R.string.camera_page_upright_hint : R.string.camera_page_sideways_hint));
    }

    private float zoomNow() {
        float[] can = CaptureCamera.zoomRange(requireContext());
        return Math.max(can[0], Math.min(can[1], prefs.getSpecificZoomRatio(CaptureCamera.big(requireContext()))));
    }

    private void zoom(Body b) {
        float[] can = CaptureCamera.zoomRange(b.context());
        List<Float> steps = new ArrayList<>();
        if (can[0] < 0.95f) steps.add(can[0]);
        for (float z : new float[]{1f, 2f, 3f, 5f, 10f}) if (z <= can[1] + 0.01f) steps.add(z);
        List<String> words = new ArrayList<>();
        int at = -1;
        for (int i = 0; i < steps.size(); i++) {
            words.add(times(steps.get(i)));
            if (Math.abs(steps.get(i) - zoomNow()) < 0.05f) at = i;
        }
        b.chips(words, at, i -> zoomed(steps.get(i), true));
        int all = Math.max(1, Math.round((can[1] - can[0]) * 10));
        b.slider(all, Math.round((zoomNow() - can[0]) * 10), getString(R.string.camera_page_zoom),
                p -> zoomed(can[0] + p / 10f, false));
        b.say(getString(R.string.camera_page_zoom_hint));
    }

    private void zoomed(float z, boolean settled) {
        stage.look.zoom(z);
        if (settled || prefs.getCameraSelection().isDual()) stage.changed();
    }

    private void type(Body b) {
        List<VideoCodec> can = film.codecs();
        List<String> words = new ArrayList<>();
        for (VideoCodec v : can) words.add(getString(v == VideoCodec.HEVC ? R.string.camera_page_smaller : R.string.camera_page_anywhere));
        VideoCodec now = film.codec();
        b.chips(words, can.indexOf(now), i -> {
            prefs.sharedPreferences.edit().putString(Constants.PREF_VIDEO_CODEC, can.get(i).toString()).apply();
            changed();
        });
        b.say(getString(now == VideoCodec.HEVC ? R.string.camera_page_smaller_hint : R.string.camera_page_anywhere_hint));
    }

    private void both(Body b) {
        b.chips(Arrays.asList(getString(R.string.camera_page_one_film), getString(R.string.dual_files_two)),
                prefs.isDualTwoFiles() ? 1 : 0, i -> {
                    prefs.setDualTwoFiles(i == 1);
                    changed();
                });
        b.say(getString(prefs.isDualTwoFiles() ? R.string.dual_files_two_hint : R.string.dual_files_one_hint));
        DualCameraConfig k = prefs.getDualCameraConfig();
        b.chips(Arrays.asList(getString(R.string.camera_page_back_big), getString(R.string.camera_page_front_big)),
                prefs.isDualFrontMain() ? 1 : 0, i -> config(new DualCameraConfig.Builder(k).primaryCamera(i == 1
                        ? DualCameraConfig.PrimaryCamera.FRONT : DualCameraConfig.PrimaryCamera.BACK)));
        if (prefs.isDualTwoFiles()) return;
        DualCameraConfig.PipPosition[] places = {DualCameraConfig.PipPosition.TOP_LEFT, DualCameraConfig.PipPosition.TOP_RIGHT,
                DualCameraConfig.PipPosition.BOTTOM_LEFT, DualCameraConfig.PipPosition.BOTTOM_RIGHT};
        b.chips(Arrays.asList(getString(R.string.camera_page_top_left), getString(R.string.camera_page_top_right),
                getString(R.string.camera_page_bottom_left), getString(R.string.camera_page_bottom_right)),
                Arrays.asList(places).indexOf(k.getPipPosition()), i -> config(new DualCameraConfig.Builder(k).pipPosition(places[i])));
        DualCameraConfig.PipSize[] sizes = {DualCameraConfig.PipSize.SMALL, DualCameraConfig.PipSize.MEDIUM, DualCameraConfig.PipSize.LARGE};
        b.chips(Arrays.asList(getString(R.string.camera_page_small), getString(R.string.camera_page_medium),
                getString(R.string.camera_page_large)), Arrays.asList(sizes).indexOf(k.getPipSize()),
                i -> config(new DualCameraConfig.Builder(k).pipSize(sizes[i])));
        b.several(Arrays.asList(getString(R.string.camera_page_white_edge), getString(R.string.camera_page_round_corners)),
                new boolean[]{k.isShowPipBorder(), k.isRoundPipCorners()}, i -> config(i == 0
                        ? new DualCameraConfig.Builder(k).showPipBorder(!k.isShowPipBorder())
                        : new DualCameraConfig.Builder(k).roundPipCorners(!k.isRoundPipCorners())));
        BothSketch sketch = new BothSketch(b.context(), !film.upright());
        b.slider(MOST_SPACE, Math.min(MOST_SPACE, k.getPipMarginDp()), getString(R.string.camera_page_edge_space), p -> {
            // Not config(): that lays the choices out anew, and the slider under the finger with them.
            prefs.saveDualCameraConfig(new DualCameraConfig.Builder(prefs.getDualCameraConfig()).pipMarginDp(p).build());
            sketch.invalidate();
        });
        b.put(sketch);
    }

    private void config(DualCameraConfig.Builder b) {
        prefs.saveDualCameraConfig(b.build());
        changed();
    }

    private void tickPlace(boolean on) {
        if (on && ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            placeAsk.launch(Manifest.permission.ACCESS_FINE_LOCATION);
            return;
        }
        savePlace(on);
    }

    private void savePlace(boolean on) {
        prefs.sharedPreferences.edit().putBoolean(Constants.PREF_EMBED_LOCATION_DATA, on).apply();
    }

    // ── words and numbers ───────────────────────────────────────────────────

    private void number(int title, int min, int max, int now, String range, int low, int high, String key) {
        NumberInputBottomSheetFragment.newInstance(getString(title), min, max, now, range, low, high,
                low > 0 ? getString(R.string.bitrate_info_warning_low) : null,
                high > 0 ? getString(R.string.bitrate_info_warning_high) : null, key).show(getParentFragmentManager(), key);
    }

    private String name(Size s) {
        return CaptureRule.quality(s.getWidth(), s.getHeight());
    }

    private String name(@Nullable FilmShape.Shape s) {
        Size f = film.film();
        if (s == null) {
            return String.format(Locale.US, "%.1f:1", Math.max(f.getWidth(), f.getHeight()) / (float) film.side());
        }
        boolean up = film.upright();
        switch (s) {
            case WIDE: return up ? "9:16" : "16:9";
            case CLASSIC: return up ? "3:4" : "4:3";
            case SQUARE: return "1:1";
            default: return getString(R.string.camera_page_full);
        }
    }

    private static String times(float z) {
        return z == Math.round(z) ? Math.round(z) + "×" : String.format(Locale.getDefault(), "%.1f×", z);
    }
}
