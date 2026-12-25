package com.fadcam.ui.livepage;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Point;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Size;
import android.view.Display;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.fadrec.RecordingGeometry;
import com.fadcam.fadrec.ScreenStamp;
import com.fadcam.fadrec.encoding.DualEncoderCapabilityChecker;
import com.fadcam.fadrec.ui.ScreenRecordingSettingsFragment;
import com.fadcam.fadrec.ui.fan.FanLook;
import com.fadcam.ui.BaseFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.capture.CaptureRule;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.livepage.LivePage.Body;
import com.fadcam.ui.livepage.LivePage.Choice;
import com.fadcam.ui.picker.NumberInputBottomSheetFragment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

/** "Screen recorder": this phone's own screen as a recording will show it, with its shape, what is cut off or stays black, and its stamp. */
public class ScreenPageFragment extends BaseFragment {

    private static final String TAG = "ScreenPage";
    private static final int[] DETAILS = {0, 4, 8, 16, 30};
    private static final String ASK_DETAIL = "screen_page_detail";

    private final Handler main = new Handler(Looper.getMainLooper());
    private SharedPreferencesManager prefs;
    private LivePage page;
    private NewFileChoice newFile;
    private SoundWaves waves;
    private ScreenLookView look;
    @Nullable private Bitmap shot;
    private TextView size, left, said;
    private long free = -1L;
    @Nullable private String wanted;

    private final ActivityResultLauncher<String> ask = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted && wanted != null) sound(wanted);
                wanted = null;
                if (page != null) page.refresh();
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        prefs = SharedPreferencesManager.getInstance(c);
        page = new LivePage(c, getString(R.string.screen_page_title), () -> OverlayNavUtil.dismiss(requireActivity()));
        page.setId(R.id.screen_page);
        newFile = new NewFileChoice(this, this::changed);
        waves = new SoundWaves(c, prefs, this::changed);
        look = new ScreenLookView(c);
        look.setId(R.id.screen_page_picture);
        page.stage.addView(look);
        size = LivePage.glass(c, "", true);
        size.setId(R.id.screen_page_size);
        SheetKit.label(size, getString(R.string.camera_page_size_hint));
        page.stage.addView(size, at(Gravity.TOP | Gravity.START));
        left = LivePage.glass(c, "", true);
        SheetKit.label(left, getString(R.string.screen_page_left_hint));
        page.stage.addView(left, at(Gravity.TOP | Gravity.END));
        said = LivePage.glass(c, "", false);
        said.setId(R.id.screen_page_said);
        page.stage.addView(said, at(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        choices(c);
        shoot(requireActivity());
        FreeRoom.ask(c, bytes -> {
            free = bytes;
            paint();
        });
        return page;
    }

    private FrameLayout.LayoutParams at(int gravity) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, gravity);
        int m = SheetKit.dp(requireContext(), 10);
        lp.setMargins(m, m, m, m);
        return lp;
    }

    @Override public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        super.onViewCreated(v, state);
        newFile.listen();
        getParentFragmentManager().setFragmentResultListener(ASK_DETAIL, getViewLifecycleOwner(),
                (k, b) -> detail(b.getInt(NumberInputBottomSheetFragment.RESULT_NUMBER)));
        changed();
    }

    @Override public void onResume() {
        super.onResume();
        page.refresh();
        main.post(ticking);
    }

    @Override public void onPause() {
        main.removeCallbacks(ticking);
        super.onPause();
    }

    /** What stands on the screen as the page opens is the picture; nothing is recorded and nothing is kept. */
    private void shoot(Activity a) {
        View whole = a.getWindow().getDecorView();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || whole.getWidth() == 0 || whole.getHeight() == 0) return;
        Bitmap b = Bitmap.createBitmap(Math.max(1, whole.getWidth() / 2), Math.max(1, whole.getHeight() / 2), Bitmap.Config.ARGB_8888);
        try {
            PixelCopy.request(a.getWindow(), b, how -> {
                if (how != PixelCopy.SUCCESS) return;
                shot = b;
                look.shot(b);
                changed();      // the small pictures of Fill and Fit show it too
            }, main);
        } catch (IllegalArgumentException e) {
            FLog.w(TAG, "no picture of the screen: " + e);
        }
    }

    // ── the picture ─────────────────────────────────────────────────────────

    private Display display() {
        return ((WindowManager) requireContext().getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay();
    }

    private Point screen() {
        Point p = new Point();
        display().getRealSize(p);
        return p;
    }

    /**
     * {across, down} of the next recording. A film plays the way the screen was for most of it whatever FadCam's
     * "Orientation" says ({@link com.fadcam.fadrec.TurnedScreen}), so there is no such choice here; the old page has it.
     */
    private int[] film() {
        Size s = prefs.getScreenRecordingResolution();
        Point d = screen();
        int hi = Math.max(s.getWidth(), s.getHeight()), lo = Math.min(s.getWidth(), s.getHeight());
        boolean wide = d.x > d.y;
        int[] f = RecordingGeometry.recordingSize(wide ? hi : lo, wide ? lo : hi, RecordingGeometry.AUTO);
        return new int[]{RecordingGeometry.wholeBlocks(f[0]), RecordingGeometry.wholeBlocks(f[1])};
    }

    private int bits() {
        int[] f = film();
        int own = prefs.getScreenRecordingBitrate();
        return own > 0 ? own : RecordingGeometry.autoBitrate(f[0], f[1], prefs.getScreenRecordingFrameRate());
    }

    private final Runnable ticking = new Runnable() {
        @Override public void run() {
            paint();
            main.postDelayed(this, 500L);
        }
    };

    private void paint() {
        if (page == null || !isAdded()) return;
        int[] f = film();
        Point d = screen();
        look.film(f[0], f[1], d.x, d.y);
        look.fill(prefs.isScreenFilmFill());
        look.stamp(ScreenStamp.words(requireContext(), prefs));
        look.wave(Constants.AUDIO_SOURCE_NONE.equals(prefs.getScreenRecordingAudioSource()) ? null : waves.picture());
        long all = bits() + (Constants.AUDIO_SOURCE_NONE.equals(prefs.getScreenRecordingAudioSource()) ? 0L : 192_000L);
        size.setText(getString(R.string.camera_page_size, Math.max(1L, Math.round(all * 60d / 8d / 1_000_000d))));
        left.setText(getString(R.string.camera_page_left, CaptureRule.leftLabel(CaptureRule.secondsLeft(free, all))));
        float is = f[0] / (float) f[1], shows = d.x / (float) d.y;
        boolean sides = prefs.isScreenFilmFill() ? is < shows : is > shows;     // the edges that are cut, or where it is black
        String numbers = getString(R.string.screen_page_numbers, f[0], f[1]);
        said.setText(prefs.isScreenRecordingInProgress() ? getString(R.string.screen_page_take)
                : Math.abs(is / shows - 1f) < 0.02f ? numbers
                : numbers + " · " + (prefs.isScreenFilmFill()
                        ? getString(sides ? R.string.screen_page_cut_sides : R.string.screen_page_cut_ends, stays(is / shows))
                        : getString(sides ? R.string.screen_page_bars_sides : R.string.screen_page_bars_ends)));
    }

    /** How much of the screen a filled film keeps, in whole per cent. */
    private static int stays(float shapes) {
        return Math.round(100f * Math.min(shapes, 1f / shapes));
    }

    private void changed() {
        if (page == null || !isAdded()) return;
        paint();
        page.refresh();
    }

    // ── the choices ─────────────────────────────────────────────────────────

    private void choices(Context c) {
        Choice sizeOf = new Choice("hd", getString(R.string.screen_page_size), () -> name(prefs.getScreenRecordingResolution()), this::sizes)
                .id(R.id.screen_page_quality);
        page.tiles(new int[]{2, 2}, sizeOf,
                new Choice("speed", getString(R.string.camera_page_rate), () -> String.valueOf(prefs.getScreenRecordingFrameRate()), this::rate)
                        .id(R.id.screen_page_rate),
                new Choice("tune", getString(R.string.camera_page_detail), () -> prefs.getScreenRecordingBitrate() > 0
                        ? getString(R.string.camera_page_mbps, prefs.getScreenRecordingBitrate() / 1_000_000)
                        : getString(R.string.camera_page_auto), this::details).id(R.id.screen_page_detail),
                new Choice("volume_up", getString(R.string.sound_page_title), () -> heard(prefs.getScreenRecordingAudioSource()), this::sounds)
                        .id(R.id.screen_page_sound));
        page.section(getString(R.string.screen_page_button));
        page.row(new Choice("radio_button_checked", getString(R.string.fan_look_title), () -> getString(FanLook.fan(requireContext())
                ? R.string.fan_look_fan : R.string.fan_look_classic), this::fan).id(R.id.screen_page_fan));
        page.row(fanTick("smart_toy", R.string.fan_joybot_tab_title, FanLook.JOYBOT_TAB));
        page.row(fanTick("swipe", R.string.fan_slide_title, FanLook.SLIDE));
        page.row(Choice.tick("pause_circle", getString(R.string.screen_page_menu_pause), "", prefs::isMenuAutoPauseEnabled,
                prefs::setMenuAutoPauseEnabled));
        page.row(Choice.tick("palette", getString(R.string.screen_page_tint), "", prefs::isFloatingButtonTintEnabled,
                prefs::setFloatingButtonTintEnabled));
        page.section(getString(R.string.camera_page_more));
        page.row(new Choice("bolt", getString(R.string.screen_stay_ready_title), () -> getString(MediaProjectionHelper.stayReady(requireContext())
                ? R.string.setting_on : R.string.setting_off), this::ready).id(R.id.screen_page_ready));
        page.row(newFile.row());
        page.row(new Choice("graphic_eq", getString(R.string.screen_page_waves), waves::now, waves::fill).id(R.id.screen_page_waves)
                .cannot(() -> Constants.AUDIO_SOURCE_NONE.equals(prefs.getScreenRecordingAudioSource())
                        ? getString(R.string.screen_page_waves_silent) : null));
        page.row(Choice.tick("picture_in_picture_alt", getString(R.string.screen_page_webcam), "", this::webcam,
                on -> prefs.sharedPreferences.edit().putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, on).apply())
                .shown(DualEncoderCapabilityChecker::supportsDualHardwareEncode));
        page.row(LongTakes.row(c));
        page.foot(SheetKit.pillButton(c, getString(R.string.camera_page_old), false,
                v -> OverlayNavUtil.show(requireActivity(), new ScreenRecordingSettingsFragment(), "ScreenRecordingSettingsFragment")));
        page.open(sizeOf);
    }

    private boolean webcam() {
        return prefs.sharedPreferences.getBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, false);
    }

    /** Two that belong to the fan. */
    private Choice fanTick(String icon, int title, String key) {
        return Choice.tick(icon, getString(title), "", () -> key.equals(FanLook.SLIDE) ? FanLook.slide(requireContext())
                : FanLook.joybotTab(requireContext()), on -> FanLook.set(requireContext(), key, on)).shown(() -> FanLook.fan(requireContext()));
    }

    private void fan(Body b) {
        b.chips(Arrays.asList(getString(R.string.fan_look_fan), getString(R.string.fan_look_classic)), FanLook.fan(b.context()) ? 0 : 1,
                i -> FanLook.set(b.context(), FanLook.FAN, i == 0));
        b.say(getString(FanLook.fan(b.context()) ? R.string.screen_page_fan_hint : R.string.screen_page_classic_hint));
    }

    private void ready(Body b) {
        b.chips(Arrays.asList(getString(R.string.setting_off), getString(R.string.setting_on)), MediaProjectionHelper.stayReady(b.context()) ? 1 : 0,
                i -> MediaProjectionHelper.setStayReady(b.context(), i == 1));
        b.say(getString(R.string.screen_stay_ready_about));
    }

    // sizes: the screen's own shape, whole and smaller, then the usual ones that fit in it

    private Size whole() {
        Point d = screen();
        return new Size(Math.max(d.x, d.y), Math.min(d.x, d.y));
    }

    private Size part(float f) {
        Size s = whole();
        return new Size(Math.round(s.getWidth() * f) / 8 * 8, Math.round(s.getHeight() * f) / 8 * 8);
    }

    private List<Size> can() {
        Size all = whole();
        List<Size> out = new ArrayList<>();
        out.add(all);
        for (float f : new float[]{0.75f, 0.5f, 0.35f}) {
            Size s = part(f);
            if (s.getWidth() >= 640 && s.getHeight() >= 360) out.add(s);
        }
        for (int[] s : new int[][]{{3840, 2160}, {2560, 1440}, {1920, 1080}, {1280, 720}, {854, 480}}) {
            Size z = new Size(s[0], s[1]);
            if (s[0] <= all.getWidth() && s[1] <= all.getHeight() && !out.contains(z)) out.add(z);
        }
        return out;
    }

    private String name(Size s) {
        if (s.equals(whole())) return getString(R.string.screen_page_whole);
        if (s.equals(part(0.75f))) return "¾";
        if (s.equals(part(0.5f))) return "½";
        if (s.equals(part(0.35f))) return "⅓";
        return CaptureRule.quality(s.getWidth(), s.getHeight());
    }

    private void sizes(Body b) {
        List<Size> can = can();
        Size s = prefs.getScreenRecordingResolution();
        Size now = new Size(Math.max(s.getWidth(), s.getHeight()), Math.min(s.getWidth(), s.getHeight()));
        if (!can.contains(now)) can.add(now);
        List<String> words = new ArrayList<>();
        for (Size z : can) words.add(name(z));
        b.chips(words, can.indexOf(now), i -> {
            prefs.setScreenRecordingResolution(can.get(i).getWidth(), can.get(i).getHeight());
            paint();
        });
        float mine = now.getWidth() / (float) now.getHeight(), screen = whole().getWidth() / (float) whole().getHeight();
        if (now.equals(whole()) || Math.abs(mine / screen - 1f) < 0.02f) {
            b.say(getString(now.equals(whole()) ? R.string.screen_page_whole_hint : R.string.screen_page_part_hint));
            return;
        }
        b.put(new FillFitCards(b.context(), prefs.isScreenFilmFill(), small -> {
            int[] f = film();
            Point d = screen();
            small.film(f[0], f[1], d.x, d.y);
            small.shot(shot);
        }, fill -> {
            prefs.setScreenFilmFill(fill);
            changed();
        }));
        b.say(prefs.isScreenFilmFill() ? getString(R.string.screen_page_other_cut, stays(mine / screen))
                : getString(R.string.screen_page_other_hint));
    }

    private void rate(Body b) {
        TreeSet<Integer> can = new TreeSet<>(Arrays.asList(24, 30, 60));
        int own = Math.round(display().getRefreshRate());
        if (own >= 24 && own <= 120) can.add(own);
        can.add(prefs.getScreenRecordingFrameRate());
        List<Integer> all = new ArrayList<>(can);
        List<String> words = new ArrayList<>();
        for (int r : all) words.add(String.valueOf(r));
        int now = prefs.getScreenRecordingFrameRate();
        b.chips(words, all.indexOf(now), i -> {
            prefs.setScreenRecordingFrameRate(all.get(i));
            paint();
        });
        b.say(getString(now >= 50 ? R.string.screen_page_rate_60 : R.string.screen_page_rate_30));
    }

    private void details(Body b) {
        int now = prefs.getScreenRecordingBitrate() / 1_000_000;
        b.numbers(DETAILS, now, n -> n == 0 ? getString(R.string.camera_page_auto) : getString(R.string.camera_page_mbps, n), this::detail,
                () -> NumberInputBottomSheetFragment.newInstance(getString(R.string.camera_page_detail_title), 1, 50, now > 0 ? now : 8,
                        getString(R.string.screen_rec_bitrate_range), 3, 20, getString(R.string.screen_rec_bitrate_low_hint),
                        getString(R.string.screen_rec_bitrate_high_hint), ASK_DETAIL).show(getParentFragmentManager(), ASK_DETAIL));
        b.say(now > 0 ? getString(R.string.screen_page_detail_own) : getString(R.string.camera_page_detail_auto, bits() / 1_000_000f));
    }

    private void detail(int mbps) {
        prefs.setScreenRecordingBitrate(mbps * 1_000_000);
        changed();
    }

    private String heard(String from) {
        return getString(Constants.AUDIO_SOURCE_NONE.equals(from) ? R.string.screen_page_silent
                : Constants.AUDIO_SOURCE_INTERNAL.equals(from) ? R.string.screen_page_inside : R.string.sound_page_mic);
    }

    private void sounds(Body b) {
        String now = prefs.getScreenRecordingAudioSource();
        List<String> from = new ArrayList<>();
        from.add(Constants.AUDIO_SOURCE_MIC);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) from.add(Constants.AUDIO_SOURCE_INTERNAL);
        from.add(Constants.AUDIO_SOURCE_NONE);
        List<String> words = new ArrayList<>();
        for (String s : from) words.add(heard(s));
        b.chips(words, from.indexOf(now), i -> {
            String to = from.get(i);
            if (!Constants.AUDIO_SOURCE_NONE.equals(to) && ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                wanted = to;
                ask.launch(Manifest.permission.RECORD_AUDIO);
                return;
            }
            sound(to);
        });
        b.say(getString(Constants.AUDIO_SOURCE_NONE.equals(now) ? R.string.screen_page_silent_hint
                : Constants.AUDIO_SOURCE_INTERNAL.equals(now) ? R.string.screen_page_inside_hint : R.string.screen_page_mic_hint));
    }

    private void sound(String from) {
        prefs.setScreenRecordingAudioSource(from);
        paint();
    }
}
