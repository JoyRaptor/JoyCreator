package com.fadcam.ui.capture;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.motion.domain.detector.EfficientDetLite1Detector.DetectionResult;
import com.fadcam.ui.MotionLabSettingsFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.livepage.LivePage.Body;
import com.fadcam.ui.livepage.LivePage.Choice;
import com.fadcam.ui.picker.NumberInputBottomSheetFragment;
import com.fadcam.ui.type.Type;

/** "Motion Lab": the camera looks, a glow shows what moves, and the bar says when a take would film (FR1-detect). */
public final class MotionPageFragment extends ScenePage {
    private static final int[] AFTER = {2, 5, 10, 30, 60}, LOOKS = {3, 6, 10, 15}, WAIT = {0, 220, 500, 1000, 2000};
    private static final String ASK_AFTER = "motion_page_after", ASK_LOOKS = "motion_page_looks", ASK_WAIT = "motion_page_wait";

    @Nullable private SceneWatch.Scene last;
    /** The live numbers, while they are open. */
    @Nullable private TextView numbers;

    @Override int title() {
        return R.string.settingshub_motion_lab;
    }

    @Override int id() {
        return R.id.motion_page;
    }

    @Override boolean names() {
        return false;
    }

    @Override public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        super.onViewCreated(v, state);
        typed(ASK_AFTER, n -> prefs.setMotionPostRollMs(n * 1000));
        typed(ASK_LOOKS, prefs::setMotionAnalysisFps);
        typed(ASK_WAIT, prefs::setMotionDebounceMs);
    }

    private void typed(String key, java.util.function.IntConsumer save) {
        getParentFragmentManager().setFragmentResultListener(key, getViewLifecycleOwner(), (k, b) -> {
            save.accept(b.getInt(NumberInputBottomSheetFragment.RESULT_NUMBER));
            page.refresh();
        });
    }

    private void ask(String key, int title, int from, int to, int now, int hint) {
        NumberInputBottomSheetFragment.newInstance(getString(title), from, to, now, from + " - " + to, from, to,
                getString(hint), getString(hint), key).show(getParentFragmentManager(), key);
    }

    @Override CharSequence words(@NonNull SceneWatch.Scene s) {
        last = s;
        if (numbers != null && numbers.isShown()) numbers.setText(numbers(s));
        switch (s.state) {
            case RECORDING: return getString(R.string.motion_page_films);
            case POST_ROLL: return getString(R.string.motion_page_films_on, s.left);
            case PENDING: return getString(R.string.motion_page_moves);
            default: return getString(s.shakes ? R.string.motion_page_shakes : R.string.motion_page_still);
        }
    }

    private CharSequence numbers(@Nullable SceneWatch.Scene s) {
        if (s == null) return getString(R.string.motion_page_numbers_none);
        StringBuilder known = new StringBuilder();
        for (DetectionResult d : s.things) {
            known.append(known.length() == 0 ? "" : ", ").append(d.className).append(' ').append(Math.round(d.confidence * 100f)).append('%');
        }
        return getString(R.string.motion_page_numbers_say, s.score, s.start, s.stop, s.area * 100f, s.strong * 100f, s.change * 100f,
                s.most * 100f, known.length() == 0 ? getString(R.string.motion_page_nobody) : known);
    }

    // ── the choices ─────────────────────────────────────────────────────────

    @Override void choices(@NonNull Context c) {
        page.row(Choice.tick("motion_photos_on", getString(R.string.motion_page_on), () -> about(R.string.motion_page_on_hint),
                this::waits, this::waits).id(R.id.motion_page_on));
        Choice easy = new Choice("tune", getString(R.string.motion_page_easy), () -> String.valueOf(prefs.getMotionSensitivity()), this::easy)
                .id(R.id.motion_page_easy);
        page.tiles(new int[]{3}, easy,
                new Choice("timer", getString(R.string.motion_page_after), () -> seconds(prefs.getMotionPostRollMs()), this::after)
                        .id(R.id.motion_page_after),
                new Choice("visibility", getString(R.string.motion_page_looks), () -> String.valueOf(prefs.getMotionAnalysisFps()), this::looks)
                        .id(R.id.motion_page_looks));
        page.section(getString(R.string.camera_page_more));
        page.row(new Choice("hourglass_top", getString(R.string.motion_page_wait), () -> wait(prefs.getMotionDebounceMs()), this::wait)
                .id(R.id.motion_page_wait));
        page.row(Choice.tick("flashlight_on", getString(R.string.motion_page_light), getString(R.string.motion_page_light_hint),
                prefs::isMotionAutoTorchEnabled, prefs::setMotionAutoTorchEnabled).id(R.id.motion_page_light));
        page.row(Choice.tick("center_focus_strong", getString(R.string.motion_page_ours), getString(R.string.motion_page_ours_hint),
                () -> cc.joycreator.watch.TakeWatch.chosen(c), on -> {
                    cc.joycreator.watch.TakeWatch.choose(c, on);
                    page.refresh();
                }).id(R.id.motion_page_ours));
        page.row(Choice.tick("person", getString(R.string.motion_page_person), getString(R.string.motion_page_person_hint),
                () -> cc.joycreator.watch.TakeWatch.personKeeps(c), on -> cc.joycreator.watch.TakeWatch.personKeeps(c, on))
                .id(R.id.motion_page_person).shown(() -> cc.joycreator.watch.TakeWatch.chosen(c)));
        page.row(new Choice("monitoring", getString(R.string.motion_page_numbers), () -> getString(R.string.motion_page_numbers_hint), this::numbers)
                .id(R.id.motion_page_numbers));
        page.foot(SheetKit.pillButton(c, getString(R.string.camera_page_old), false,
                v -> OverlayNavUtil.show(requireActivity(), new MotionLabSettingsFragment(), "MotionLabSettingsFragment")));
        page.open(easy);
    }

    private String seconds(int ms) {
        return getString(R.string.motion_page_seconds, ms % 1000 == 0 ? String.valueOf(ms / 1000) : String.valueOf(Math.round(ms / 100f) / 10f));
    }

    private String wait(int ms) {
        return ms == 0 ? getString(R.string.motion_page_wait_none) : seconds(ms);
    }

    private void easy(Body b) {
        int now = prefs.getMotionSensitivity();
        b.slider(100, now, getString(R.string.motion_page_easy_what, now), prefs::setMotionSensitivity);
        b.say(getString(R.string.motion_page_easy_hint));
    }

    private void after(Body b) {
        int now = prefs.getMotionPostRollMs() / 1000;
        b.numbers(AFTER, now, v -> seconds(v * 1000), v -> prefs.setMotionPostRollMs(v * 1000),
                () -> ask(ASK_AFTER, R.string.motion_page_after, 0, 3600, now, R.string.motion_page_after_hint));
        b.say(getString(R.string.motion_page_after_hint));
    }

    private void looks(Body b) {
        int now = prefs.getMotionAnalysisFps();
        b.numbers(LOOKS, now, String::valueOf, prefs::setMotionAnalysisFps,
                () -> ask(ASK_LOOKS, R.string.motion_page_looks, 1, 120, now, R.string.motion_page_looks_hint));
        b.say(getString(R.string.motion_page_looks_hint));
    }

    private void wait(Body b) {
        int now = prefs.getMotionDebounceMs();
        b.numbers(WAIT, now, this::wait, prefs::setMotionDebounceMs,
                () -> ask(ASK_WAIT, R.string.motion_page_wait, 0, 60000, now, R.string.motion_page_wait_hint));
        b.say(getString(R.string.motion_page_wait_hint));
    }

    private void numbers(Body b) {
        Context c = b.context();
        numbers = new TextView(c);
        numbers.setTextSize(12.5f);
        numbers.setTextColor(Studio.INK_DIM);
        numbers.setMinLines(3);
        numbers.setLineSpacing(0, 1.2f);
        Type.mono(numbers, Type.MEDIUM);
        numbers.setText(numbers(last));
        b.put(numbers);
        LinearLayout line = new LinearLayout(c);
        View copy = SheetKit.pillButton(c, getString(R.string.motion_page_copy), false, v -> {
            ((ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE))
                    .setPrimaryClip(ClipData.newPlainText(getString(R.string.settingshub_motion_lab), numbers(last)));
            JoyToast.done(c, R.string.motion_page_copied, JoyToast.LENGTH_SHORT).show();
        });
        copy.setId(R.id.motion_page_copy);
        line.addView(copy);
        b.put(line);
    }
}
