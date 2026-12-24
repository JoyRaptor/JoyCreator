package com.fadcam.ui.capture;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.CameraType;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.media.CameraSizes;
import com.fadcam.motion.domain.trigger.CaptureTrigger;
import com.fadcam.ui.BaseFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.livepage.LivePage;
import com.fadcam.ui.type.Type;

/** What the Motion Lab and Smart Detection pages share: the live camera on top, and what it notices on it and in words. */
abstract class ScenePage extends BaseFragment implements FilmStage.Host, SceneWatch.Host {

    SharedPreferencesManager prefs;
    FilmChoices film;
    LivePage page;
    TextView said;
    @Nullable Meter meter;
    private FilmStage stage;
    private SeenView seen;
    private SceneWatch watch;

    private final ActivityResultLauncher<String> cameraAsk = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) LivePage.appSettings(requireContext());
                if (stage != null) stage.changed();
            });

    abstract int title();
    abstract int id();
    /** Frames with names; otherwise a glow where something moves. */
    abstract boolean names();
    abstract void choices(@NonNull Context c);
    /** What the picture shows, in words. */
    abstract CharSequence words(@NonNull SceneWatch.Scene s);

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        prefs = SharedPreferencesManager.getInstance(c);
        film = new FilmChoices(c);
        page = new LivePage(c, getString(title()), () -> OverlayNavUtil.dismiss(requireActivity()));
        page.setId(id());
        stage = new FilmStage(c, page.stage, film, this, false);
        seen = new SeenView(c, names());
        seen.setId(R.id.motion_page_seen);
        stage.over(seen);
        page.stage.addView(notice(c), new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        watch = new SceneWatch(c, stage::live, this);
        choices(c);
        return page;
    }

    /** The words, and under them how much moves and where filming starts. */
    private View notice(Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(SheetKit.dp(c, 14), SheetKit.dp(c, 8), SheetKit.dp(c, 14), SheetKit.dp(c, 9));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x99000000);
        g.setCornerRadius(SheetKit.dp(c, 18));
        box.setBackground(g);
        said = new TextView(c);
        said.setId(R.id.motion_page_said);
        said.setTextSize(13f);
        said.setTextColor(Studio.INK);
        said.setGravity(Gravity.CENTER);
        said.setMaxLines(2);
        said.setMaxWidth(SheetKit.dp(c, 260));
        Type.body(said, Type.SEMIBOLD);
        said.setText(R.string.motion_page_starting);
        box.addView(said);
        if (!names()) {
            meter = new Meter(c);
            meter.setId(R.id.motion_page_meter);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(SheetKit.dp(c, 220), SheetKit.dp(c, 16));
            lp.topMargin = SheetKit.dp(c, 6);
            box.addView(meter, lp);
        }
        FrameLayout out = new FrameLayout(c);
        out.setPadding(0, SheetKit.dp(c, 10), 0, 0);
        out.addView(box);
        return out;
    }

    @Override public void onResume() {
        super.onResume();
        stage.show(true);
        watch.show(true);
        page.refresh();
    }

    @Override public void onPause() {
        watch.show(false);
        stage.show(false);
        super.onPause();
    }

    @Override public void onPicked() {
        film.settle();
        page.refresh();
    }

    @Override public void onAllow() {
        cameraAsk.launch(Manifest.permission.CAMERA);
    }

    @Override public void onScene(@NonNull SceneWatch.Scene s) {
        if (page == null || !isAdded()) return;
        if (s.frame != null) seen.lies(lies());
        seen.show(s);
        stage.covered(s.frame != null);
        said.setText(words(s));
        if (meter != null) meter.show(s);
    }

    /** The recorder looks at the picture as the camera lies in the phone. */
    private int lies() {
        try {
            CameraManager m = (CameraManager) requireContext().getSystemService(Context.CAMERA_SERVICE);
            CameraType big = CaptureCamera.big(requireContext());
            Integer turned = m.getCameraCharacteristics(CameraSizes.id(requireContext(), prefs, big)).get(CameraCharacteristics.SENSOR_ORIENTATION);
            return turned == null || !film.upright() ? 0 : turned;
        } catch (Exception gone) {
            return 0;
        }
    }

    // ── a take that waits for movement ──────────────────────────────────────

    boolean waits() {
        return CaptureTrigger.of(prefs.isMotionModeEnabled(), prefs.isSoundTriggerEnabled()) == CaptureTrigger.MOTION;
    }

    /** The same three choices as Capture's "when to record": movement and sound are never both on. */
    void waits(boolean on) {
        CaptureTrigger t = on ? CaptureTrigger.MOTION : CaptureTrigger.ALWAYS;
        prefs.setMotionModeEnabled(t.motionSwitch());
        prefs.setSoundTriggerEnabled(t.soundSwitch());
    }

    /** What such a take cannot do with the camera as it is set; else {@code hint}. */
    CharSequence about(int hint) {
        if (prefs.getCameraSelection().isDual()) return getString(R.string.motion_page_on_both);
        int rate = film.rate();
        return rate >= 60 ? getString(R.string.motion_page_on_fast, rate) : getString(hint);
    }

    /** How much moves, and the mark where filming starts. */
    @SuppressLint("ViewConstructor")
    static final class Meter extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float score, start;

        Meter(Context c) {
            super(c);
        }

        void show(@NonNull SceneWatch.Scene s) {
            score = s.score;
            start = s.start;
            invalidate();
        }

        @Override protected void onDraw(@NonNull Canvas c) {
            float w = getWidth(), h = getHeight(), top = h * 0.3f, low = h * 0.7f, round = (low - top) / 2f;
            p.setColor(Studio.INK_FAINT);
            c.drawRoundRect(0, top, w, low, round, round, p);
            // Twice as wide at the quiet end, where every mark lies.
            float now = along(score) * w, mark = along(start) * w, half = SheetKit.dp(getContext(), 1.5f);
            p.setColor(score >= start ? Studio.DANGER : Studio.ARMED);
            if (now > 1f) c.drawRoundRect(0, top, Math.max(low - top, now), low, round, round, p);
            p.setColor(Studio.INK);
            c.drawRoundRect(mark - half, 0, mark + half, h, half, half, p);
        }

        private static float along(float v) {
            return (float) Math.sqrt(Math.max(0f, Math.min(1f, v)));
        }
    }
}
