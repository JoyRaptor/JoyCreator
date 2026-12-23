package com.fadcam.ui.capture;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Size;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.VideoCodec;
import com.fadcam.dualcam.BothPreview;
import com.fadcam.dualcam.DualCameraCapability;
import com.fadcam.dualcam.DualCameraConfig;
import com.fadcam.media.FilmShape;
import com.fadcam.opengl.PhoneHold;
import com.fadcam.ui.BaseFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.VideoSettingsFragment;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.livepage.LivePage;
import com.fadcam.ui.livepage.LivePage.Body;
import com.fadcam.ui.livepage.LivePage.Choice;
import com.fadcam.ui.picker.NumberInputBottomSheetFragment;
import com.fadcam.ui.type.Type;
import com.fadcam.utils.StorageInfoCache;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

/**
 * "Camera and video": the live picture on top is what the next take films, in its shape, way up, lens, zoom and stamp,
 * and with both cameras when both are chosen; the choices under it change it as they are tapped ({@link FilmLook} keeps
 * the picture, {@link FilmChoices} knows what this phone can film, {@link LivePage} is the page).
 */
public class CameraPageFragment extends BaseFragment implements FilmLook.Host {

    private static final int[] SPLITS = {0, 500, 1024, 2048, 4096};
    private static final int[] DETAILS = {0, 8, 16, 30, 50};
    private static final String ASK_DETAIL = "camera_page_detail", ASK_SPLIT = "camera_page_split";
    private static final long LOOK_MS = 500L;

    private final Handler main = new Handler(Looper.getMainLooper());
    private SharedPreferencesManager prefs;
    private FilmChoices film;
    private FilmLook look;
    private LivePage page;
    private TextureView big, second;
    private View words, twoNames;
    private TextView wordsIcon, wordsText, wordsDo, size, left, hint, bigName, secondName;
    private LensRow lenses;
    private long free = -1L;

    private final ActivityResultLauncher<String> cameraAsk = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) openAppSettings();
                if (look != null) look.sync();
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
        picture(c);
        choices(c);
        look = new FilmLook(c, big, second, this);
        return page;
    }

    @Override public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        super.onViewCreated(v, state);
        getParentFragmentManager().setFragmentResultListener(ASK_DETAIL, getViewLifecycleOwner(),
                (k, b) -> detail(b.getInt(NumberInputBottomSheetFragment.RESULT_NUMBER)));
        getParentFragmentManager().setFragmentResultListener(ASK_SPLIT, getViewLifecycleOwner(),
                (k, b) -> split(b.getInt(NumberInputBottomSheetFragment.RESULT_NUMBER)));
        measure();
        changed();
    }

    @Override public void onResume() {
        super.onResume();
        look.show(true);
        main.post(ticking);
    }

    @Override public void onPause() {
        main.removeCallbacks(ticking);
        look.show(false);
        super.onPause();
    }

    // ── the picture ─────────────────────────────────────────────────────────

    private void picture(Context c) {
        FrameLayout s = page.stage;
        big = new TextureView(c);
        big.setId(R.id.camera_page_picture);
        LivePage.round(big);
        s.addView(big);
        second = new TextureView(c);
        second.setId(R.id.camera_page_second);
        LivePage.round(second);
        second.setVisibility(View.GONE);
        s.addView(second);
        s.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) v.post(this::place);
        });

        LinearLayout names = new LinearLayout(c);
        bigName = LivePage.glass(c, "", false);
        secondName = LivePage.glass(c, "", false);
        for (TextView n : new TextView[]{bigName, secondName}) {
            FrameLayout half = new FrameLayout(c);
            half.addView(n, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            names.addView(half, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        twoNames = names;
        s.addView(names, at(-1, -2, Gravity.TOP, 0, 48, 0, 0));

        size = LivePage.glass(c, "", true);
        size.setId(R.id.camera_page_size);
        SheetKit.label(size, getString(R.string.camera_page_size_hint));
        s.addView(size, at(-2, -2, Gravity.TOP | Gravity.START, 10, 10, 10, 0));
        left = LivePage.glass(c, "", true);
        left.setId(R.id.camera_page_left);
        SheetKit.label(left, getString(R.string.camera_page_left_hint));
        s.addView(left, at(-2, -2, Gravity.TOP | Gravity.END, 10, 10, 10, 0));
        hint = LivePage.glass(c, "", false);
        hint.setId(R.id.camera_page_hint);
        s.addView(hint, at(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 16, 0, 16, 74));

        LinearLayout w = new LinearLayout(c);
        w.setId(R.id.camera_page_words);
        w.setOrientation(LinearLayout.VERTICAL);
        w.setGravity(Gravity.CENTER);
        w.setPadding(dp(24), dp(40), dp(24), dp(64));
        w.setBackgroundColor(0xD9111114);
        wordsIcon = new TextView(c);
        wordsIcon.setTypeface(SheetKit.icons(c));
        wordsIcon.setTextSize(44);
        wordsIcon.setTextColor(Studio.INK_DIM);
        wordsIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        w.addView(wordsIcon, new LinearLayout.LayoutParams(-2, -2));
        wordsText = new TextView(c);
        wordsText.setTextSize(14);
        wordsText.setTextColor(Studio.INK);
        wordsText.setGravity(Gravity.CENTER);
        Type.body(wordsText, Type.MEDIUM);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-2, -2);
        wp.topMargin = dp(8);
        w.addView(wordsText, wp);
        wordsDo = SheetKit.pillButton(c, getString(R.string.capture_ui_camera_allow), true,
                v -> cameraAsk.launch(Manifest.permission.CAMERA));
        wordsDo.setId(R.id.camera_page_allow);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-2, -2);
        dp.topMargin = dp(14);
        w.addView(wordsDo, dp);
        words = w;
        s.addView(w);

        LinearLayout foot = new LinearLayout(c);
        foot.setPadding(dp(10), dp(6), dp(10), dp(4));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0x99000000);
        g.setCornerRadius(dp(18));
        foot.setBackground(g);
        lenses = new LensRow(c);
        lenses.setId(R.id.camera_page_lenses);
        lenses.setOnPicture(true);
        lenses.setLenses(LensList.read(c));
        lenses.setOnPick(this::pick);
        if (new DualCameraCapability(c).isSupported()) lenses.addBoth(this::pickBoth);
        foot.addView(lenses);
        s.addView(foot, at(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 8));
    }

    /** One picture over the whole stage; two files side by side, the second in its own shape. */
    private void place() {
        if (!isAdded()) return;
        int w = page.stage.getWidth(), h = page.stage.getHeight();
        if (w == 0 || h == 0) return;
        boolean two = FilmLook.twoFiles(prefs);
        int half = two ? (w - dp(4)) / 2 : w;
        lay(big, half, h, 0, 0);
        twoNames.setVisibility(two ? View.VISIBLE : View.GONE);
        second.setVisibility(two ? View.VISIBLE : View.GONE);
        if (!two) return;
        Size s = BothPreview.secondSize(requireContext(), prefs);
        // The camera draws as the phone is held in its usual way, so a turned screen turns the picture back.
        int screen = requireActivity().getWindowManager().getDefaultDisplay().getRotation() * 90;
        boolean turned = screen % 180 != 0;
        float tall = Math.max(s.getWidth(), s.getHeight()) / (float) Math.min(s.getWidth(), s.getHeight());
        float seenW = turned ? tall : 1f, seenH = turned ? 1f : tall, k = Math.min(half / seenW, h / seenH);
        int sw = Math.round(seenW * k), sh = Math.round(seenH * k), vw = turned ? sh : sw, vh = turned ? sw : sh;
        lay(second, vw, vh, w - half + (half - vw) / 2, (h - vh) / 2);
        second.setRotation(-screen);
        second.setScaleX(prefs.isDualFrontMain() ? 1f : -1f);       // a front camera shows itself as a mirror; its file does not
    }

    private static void lay(View v, int w, int h, int x, int y) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
        if (lp.width == w && lp.height == h && lp.leftMargin == x && lp.topMargin == y) return;
        lp.width = w;
        lp.height = h;
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.leftMargin = x;
        lp.topMargin = y;
        v.setLayoutParams(lp);
    }

    private FrameLayout.LayoutParams at(int w, int h, int gravity, float l, float t, float r, float b) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, gravity);
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    @Override public void onLook(@NonNull FilmLook.State s) {
        if (page == null || !isAdded()) return;
        boolean take = s == FilmLook.State.TAKE, ask = s == FilmLook.State.NOT_ALLOWED, busy = s == FilmLook.State.BUSY;
        words.setVisibility(take || ask || busy ? View.VISIBLE : View.GONE);
        wordsIcon.setText(take ? "fiber_manual_record" : ask ? "no_photography" : "videocam_off");
        wordsIcon.setTextColor(take ? Studio.DANGER : Studio.INK_DIM);
        wordsText.setText(take ? R.string.camera_page_take : ask ? R.string.camera_page_ask : R.string.camera_page_busy);
        wordsDo.setVisibility(ask ? View.VISIBLE : View.GONE);
        big.animate().alpha(s == FilmLook.State.OPENING ? 0.35f : 1f).setDuration(120).start();
        lenses.setEnabled(!take);
        paint();
    }

    @Override public void onNotAtOnce() {
        if (getContext() == null) return;
        JoyToast.warn(requireContext(), R.string.dual_not_at_once, JoyToast.LENGTH_LONG).show();
        paintAll();
    }

    private final Runnable ticking = new Runnable() {
        @Override public void run() {
            paint();
            main.postDelayed(this, LOOK_MS);
        }
    };

    /** The words on the picture. */
    private void paint() {
        if (page == null || !isAdded()) return;
        long bits = bitsASecond();
        size.setText(getString(R.string.camera_page_size, megabytes(bits)));
        left.setText(getString(R.string.camera_page_left, CaptureRule.leftLabel(CaptureRule.secondsLeft(free, bits))));
        boolean live = look.state() == FilmLook.State.LIVE;
        boolean turn = live && !film.upright() && PhoneHold.inUse() % 180 == 0 && uprightPhone();
        hint.setVisibility(turn ? View.VISIBLE : View.GONE);
        hint.setText(R.string.camera_page_turn);
    }

    /** A tablet is wide as it is usually held; its sideways film needs no turning. */
    private boolean uprightPhone() {
        android.view.Display d = requireActivity().getWindowManager().getDefaultDisplay();
        android.graphics.Point p = new android.graphics.Point();
        d.getRealSize(p);
        return d.getRotation() % 2 == 0 ? p.y > p.x : p.x > p.y;
    }

    private void paintAll() {
        if (page == null || !isAdded()) return;
        place();
        boolean dual = prefs.getCameraSelection().isDual();
        lenses.setActive(dual ? LensRow.BOTH : Lenses.activeId(requireContext(), lenses.lenses()));
        String back = getString(R.string.capture_ui_back_short), front = getString(R.string.capture_ui_front_short);
        boolean frontMain = prefs.isDualFrontMain();
        bigName.setText(getString(R.string.camera_page_file, 1, frontMain ? front : back));
        secondName.setText(getString(R.string.camera_page_file, 2, frontMain ? back : front));
        paint();
        page.refresh();
    }

    /** A choice was made. */
    private void changed() {
        film.settle();
        if (look != null) look.sync();
        paintAll();
    }

    // ── which camera ────────────────────────────────────────────────────────

    private void pick(@NonNull String id) {
        Context c = requireContext();
        List<LensRule.Lens> row = lenses.lenses();
        int i = LensRule.indexOf(row, id);
        if (i < 0 || look.take()) return;
        if (prefs.getCameraSelection().isDual()) CaptureCamera.choose(c, CameraType.BACK);
        Lenses.switchTo(c, row.get(i), false, false);
        changed();
    }

    private void pickBoth() {
        Context c = requireContext();
        if (look.take()) return;
        CaptureCamera.choose(c, CameraType.DUAL_PIP);
        prefs.setSelectedBackCameraId(new DualCameraCapability(c).getConcurrentBackCameraId());
        prefs.setSelectedPhysicalCameraId(null);
        changed();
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
                new Choice("screen_rotation", getString(R.string.camera_page_way), () -> getString(film.upright()
                        ? R.string.camera_page_upright : R.string.camera_page_sideways), this::way).id(R.id.camera_page_way));
        page.section(getString(R.string.camera_page_more));
        page.row(new Choice("picture_in_picture_alt", getString(R.string.camera_page_both), () -> getString(prefs.isDualTwoFiles()
                ? R.string.dual_files_two : R.string.camera_page_one_film), this::both).id(R.id.camera_page_both)
                .shown(() -> prefs.getCameraSelection().isDual()));
        page.row(new Choice("zoom_in", getString(R.string.camera_page_zoom), () -> times(zoomNow()), this::zoom)
                .id(R.id.camera_page_zoom)
                .cannot(() -> prefs.getCameraSelection().isDual() && !CaptureCamera.canZoomBoth()
                        ? getString(R.string.camera_page_zoom_not_both) : null));
        page.row(new Choice("content_cut", getString(R.string.camera_page_split), () -> prefs.isVideoSplittingEnabled()
                ? getString(R.string.camera_page_every, amount(prefs.getVideoSplitSizeMb()))
                : getString(R.string.camera_page_never), this::splits).id(R.id.camera_page_split)
                .cannot(() -> prefs.getCameraSelection().isDual() ? getString(R.string.camera_page_split_not_both) : null));
        page.row(new Choice("movie", getString(R.string.camera_page_type), () -> getString(film.codec() == VideoCodec.HEVC
                ? R.string.camera_page_smaller : R.string.camera_page_anywhere), this::type).id(R.id.camera_page_type));
        page.row(Choice.tick("place", getString(R.string.camera_page_place), "", prefs::isLocationEmbeddingEnabled, this::tickPlace)
                .id(R.id.camera_page_place)
                .cannot(() -> prefs.getCameraSelection().isDual() ? getString(R.string.camera_page_place_not_both) : null));
        page.foot(SheetKit.pillButton(c, getString(R.string.camera_page_old), false,
                v -> OverlayNavUtil.show(requireActivity(), new VideoSettingsFragment(), "VideoSettingsFragment")));
        page.open(quality);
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
        pickNumber(b, DETAILS, now, mb -> mb == 0 ? getString(R.string.camera_page_auto) : getString(R.string.camera_page_mbps, mb),
                this::detail, () -> number(R.string.camera_page_detail_title, 1, 200, Math.max(1, prefs.getCurrentBitrate() / 1_000_000),
                        "1 - 200 Mbps", 3, 100, ASK_DETAIL));
        b.say(now == 0 ? getString(R.string.camera_page_detail_auto, prefs.getCurrentBitrate() / 1_000_000f)
                : getString(R.string.camera_page_detail_own));
    }

    private void detail(int mbps) {
        prefs.sharedPreferences.edit().putBoolean("bitrate_mode_custom", mbps > 0).apply();
        if (mbps > 0) prefs.sharedPreferences.edit().putInt("bitrate_custom_value", mbps * 1000).apply();
        paintAll();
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
                : getString(R.string.camera_page_cut, Math.round(kept * 100))));
    }

    private void way(Body b) {
        b.chips(Arrays.asList(getString(R.string.camera_page_upright), getString(R.string.camera_page_sideways)),
                film.upright() ? 0 : 1, i -> {
                    prefs.setVideoOrientation(i == 0 ? SharedPreferencesManager.ORIENTATION_PORTRAIT
                            : SharedPreferencesManager.ORIENTATION_LANDSCAPE);
                    changed();
                });
        b.say(getString(film.upright() ? R.string.camera_page_upright_hint : R.string.camera_page_sideways_hint));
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
        look.zoom(z);
        if (settled || prefs.getCameraSelection().isDual()) look.sync();
    }

    private void splits(Body b) {
        pickNumber(b, SPLITS, prefs.isVideoSplittingEnabled() ? prefs.getVideoSplitSizeMb() : 0,
                mb -> mb == 0 ? getString(R.string.camera_page_never) : amount(mb), this::split,
                () -> number(R.string.camera_page_split_title, 10, 102400, prefs.getVideoSplitSizeMb(), "10 - 102400 MB", 0, 0, ASK_SPLIT));
        b.say(getString(R.string.camera_page_split_hint));
    }

    private void split(int mb) {
        if (mb > 0) prefs.setVideoSplitSizeMb(mb);
        prefs.setVideoSplittingEnabled(mb > 0);
        page.refresh();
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
        List<String> words = new ArrayList<>(Arrays.asList(getString(R.string.camera_page_small), getString(R.string.camera_page_medium),
                getString(R.string.camera_page_large), getString(R.string.camera_page_edges)));
        b.chips(words, Arrays.asList(sizes).indexOf(k.getPipSize()), i -> {
            if (i < sizes.length) config(new DualCameraConfig.Builder(k).pipSize(sizes[i]));
            else OverlayNavUtil.show(requireActivity(), new com.fadcam.dualcam.ui.DualCameraSettingsFragment(), "DualCameraSettingsFragment");
        });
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

    private interface Say {
        String of(int n);
    }

    /** The usual numbers, the one in use when it is another, and "Other" to type one. */
    private void pickNumber(Body b, int[] usual, int now, Say say, IntConsumer pick, Runnable other) {
        List<Integer> values = new ArrayList<>();
        for (int v : usual) values.add(v);
        if (!values.contains(now)) values.add(now);
        List<String> words = new ArrayList<>();
        for (int v : values) words.add(say.of(v));
        words.add(getString(R.string.camera_page_other));
        b.chips(words, values.indexOf(now), i -> {
            if (i < values.size()) pick.accept(values.get(i));
            else other.run();
        });
    }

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

    private static String amount(int mb) {
        return mb % 1024 == 0 ? mb / 1024 + " GB" : mb + " MB";
    }

    /** What a take writes each second: picture, second file and sound. */
    private long bitsASecond() {
        return prefs.getCurrentBitrate() + (FilmLook.twoFiles(prefs) ? 6_000_000L : 0L)
                + (prefs.isRecordAudioEnabled() ? prefs.getAudioBitrate() : 0L);
    }

    private static long megabytes(long bits) {
        return Math.max(1L, Math.round(bits * 60d / 8d / 1_000_000d));
    }

    private void measure() {
        StorageInfoCache.StorageInfo known = StorageInfoCache.getCachedStorageInfo();
        if (known != null) free = known.availableBytes;
        Context app = requireContext().getApplicationContext();
        new Thread(() -> {
            StorageInfoCache.StorageInfo s = StorageInfoCache.calculateAndCacheStorageInfo(app, SharedPreferencesManager.getInstance(app));
            if (s != null) main.post(() -> free = s.availableBytes);
        }, "camera-page-space").start();
    }

    private void openAppSettings() {
        Context c = getContext();
        if (c == null) return;
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.getPackageName(), null)));
        } catch (Exception ignored) { }
    }

    private int dp(float v) {
        return SheetKit.dp(requireContext(), v);
    }
}
