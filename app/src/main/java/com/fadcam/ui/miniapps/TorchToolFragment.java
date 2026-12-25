package com.fadcam.ui.miniapps;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.BaseFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.livepage.LivePage;
import com.fadcam.ui.livepage.LivePage.Choice;
import com.fadcam.ui.picker.NumberInputBottomSheetFragment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import cc.joycreator.torch.Lamp;
import cc.joycreator.torch.ScreenLight;
import cc.joycreator.torch.TorchBeat;
import cc.joycreator.torch.TorchLook;
import cc.joycreator.torch.TorchRun;

/** "Torch": the lamp as one big button, how it flashes, when it goes out by itself, and the screen as a light. */
public class TorchToolFragment extends BaseFragment {

    private static final String ASK_TIME = "torch_time";
    /** The usual times, in seconds and in order. */
    private static final int[] TIMES = {0, 30, 60, 120, 300, 600, 900, 1800, 3600};
    private static final int[] TIME_WORDS = {R.string.torch_timer_off, R.string.torch_timer_30s, R.string.torch_timer_1m,
            R.string.torch_timer_2m, R.string.torch_timer_5m, R.string.torch_timer_10m, R.string.torch_timer_15m,
            R.string.torch_timer_30m, R.string.torch_timer_1h};
    /** Seconds, minutes and hours: how long each is, the most of them, the number that stands there first, its name. */
    private static final int[] UNITS = {1, 60, 3600}, MOST = {86400, 9999, 999}, FIRST = {45, 20, 2};
    private static final int[] UNIT_WORDS = {R.string.torch_custom_unit_seconds, R.string.torch_custom_unit_minutes, R.string.torch_custom_unit_hours};

    private final Runnable changed = this::changed;
    private Lamp lamp;
    private LivePage page;
    private TorchLook look;
    @Nullable private ScreenLight white;
    private boolean wasOn, asksUnit;
    private int unit = 1;

    public static TorchToolFragment newInstance() { return new TorchToolFragment(); }

    @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        lamp = Lamp.of(c);
        if (state != null) unit = state.getInt(ASK_TIME, 1);
        page = new LivePage(c, getString(R.string.mini_app_torch_title), () -> OverlayNavUtil.dismiss(requireActivity()));
        page.setId(R.id.torch_page);
        look = new TorchLook(c);
        look.setId(R.id.torch_page_look);
        page.stage.addView(look);
        Choice beat = new Choice("flare", getString(R.string.torch_patterns), () -> getString(name(lamp.beat())), this::beats).id(R.id.torch_page_beat);
        page.tiles(new int[]{2}, beat, new Choice("timer", getString(R.string.torch_timer_label), () -> length(lamp.burn()), this::times)
                .id(R.id.torch_page_time));
        page.row(Choice.tick("brightness_high", getString(R.string.torch_screen_light_label), getString(R.string.torch_screen_light_desc),
                () -> white != null, on -> screen()).id(R.id.torch_page_screen));
        page.open(beat);
        return page;
    }

    @Override public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        super.onViewCreated(v, state);
        getParentFragmentManager().setFragmentResultListener(ASK_TIME, getViewLifecycleOwner(), (k, b) -> {
            int n = b.getInt(NumberInputBottomSheetFragment.RESULT_NUMBER, 0);
            if (n > 0) lamp.offAfter(n * (long) unit * 1000);
        });
    }

    @Override public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(ASK_TIME, unit);
    }

    @Override public void onStart() {
        super.onStart();
        wasOn = lamp.on();
        lamp.listen(changed);
        changed();
    }

    @Override public void onStop() {
        lamp.leave(changed);
        super.onStop();
    }

    @Override public void onDestroyView() {
        if (white != null) white.dismiss();
        super.onDestroyView();
    }

    /** Back puts everything out; the page's own arrow leaves the torch burning. */
    @Override protected boolean onBackPressed() {
        lamp.out();
        OverlayNavUtil.dismiss(requireActivity());
        return true;
    }

    private void changed() {
        boolean on = lamp.on();
        if (wasOn && !on && white != null) white.dismiss();
        wasOn = on;
        look.changed();
        page.refresh();
    }

    // ---- its flashes

    private static int name(TorchBeat b) {
        return b == TorchBeat.SOS ? R.string.torch_pattern_sos : b == TorchBeat.STROBE ? R.string.torch_pattern_strobe : R.string.torch_pattern_steady;
    }

    private void beats(LivePage.Body b) {
        List<String> words = new ArrayList<>();
        for (TorchBeat x : TorchBeat.values()) words.add(getString(name(x)));
        TorchBeat now = lamp.beat();
        b.chips(words, now.ordinal(), i -> lamp.beat(TorchBeat.values()[i]));
        b.say(getString(now == TorchBeat.SOS ? R.string.pattern_sos_desc : now == TorchBeat.STROBE ? R.string.pattern_strobe_desc
                : R.string.pattern_steady_desc));
    }

    // ---- when it goes out

    private String length(long ms) {
        for (int i = 0; i < TIMES.length; i++) if (TIMES[i] * 1000L == ms) return getString(TIME_WORDS[i]);
        return TorchRun.clock(ms);
    }

    private void times(LivePage.Body b) {
        long now = lamp.burn();
        int at = Arrays.binarySearch(TIMES, (int) (now / 1000));
        List<String> words = new ArrayList<>();
        for (int w : TIME_WORDS) words.add(getString(w));
        if (at < 0) {
            at = words.size();
            words.add(length(now));
        }
        int own = words.size();
        words.add(getString(R.string.torch_timer_custom_duration));
        b.chips(words, at, i -> {
            asksUnit = i == own;
            if (i < TIMES.length) lamp.offAfter(TIMES[i] * 1000L);
        });
        if (!asksUnit) {
            b.say(getString(R.string.torch_timer_picker_helper));
            return;
        }
        b.say(getString(R.string.torch_timer_custom_unit_helper));
        List<String> units = new ArrayList<>();
        for (int w : UNIT_WORDS) units.add(getString(w));
        b.chips(units, -1, this::typeTime);
    }

    /** So many seconds, minutes or hours, typed. */
    private void typeTime(int which) {
        asksUnit = false;
        unit = UNITS[which];
        int most = MOST[which];
        NumberInputBottomSheetFragment.newInstance(getString(R.string.torch_timer_custom_title), 1, most, FIRST[which],
                getString(UNIT_WORDS[which]), 0, most, "", "", ASK_TIME).show(getParentFragmentManager(), ASK_TIME);
    }

    // ---- the screen as a light

    private void screen() {
        if (white != null) return;
        white = new ScreenLight(requireContext());
        white.setOnDismissListener(d -> {
            white = null;
            if (getView() != null) page.refresh();
        });
        white.show();
    }
}
