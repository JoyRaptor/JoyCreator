package com.fadcam.ui.livepage;

import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.ui.BaseFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.livepage.LivePage.Body;
import com.fadcam.ui.livepage.LivePage.Choice;
import com.fadcam.ui.picker.NumberInputBottomSheetFragment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import cc.joycreator.light.ScreenLight;
import cc.joycreator.light.Torch;
import cc.joycreator.light.TorchView;

/** "Torch": a big torch to press, how it shines, when it goes off by itself, and the screen as a light. */
public class TorchPageFragment extends BaseFragment implements Torch.Ear {

    private static final int S = 1000, M = 60 * S;
    private static final int[] AFTER = {0, 30 * S, M, 2 * M, 5 * M, 10 * M, 15 * M, 30 * M, 60 * M};
    private static final int[] AFTER_WORDS = {R.string.torch_page_stays, R.string.torch_timer_30s, R.string.torch_timer_1m,
            R.string.torch_timer_2m, R.string.torch_timer_5m, R.string.torch_timer_10m, R.string.torch_timer_15m,
            R.string.torch_timer_30m, R.string.torch_timer_1h};
    private static final int[] HOW = {R.string.torch_pattern_steady, R.string.torch_pattern_strobe, R.string.torch_pattern_sos};
    private static final int[] HOW_SAYS = {R.string.torch_page_steady, R.string.torch_page_strobe, R.string.torch_page_sos};
    private static final String ASK_MINUTES = "torch_page_minutes", ASK_SECONDS = "torch_page_seconds";

    private final Handler main = new Handler(Looper.getMainLooper());
    private Torch torch;
    private LivePage page;
    private TorchView look;
    private TextView said;
    @Nullable private Dialog white;
    /** The time last chosen here, so its pill stays lit while it counts down. */
    private long chose;
    private String was = "";

    private final Runnable ticking = new Runnable() {
        @Override public void run() {
            say();
            main.postDelayed(this, 500);
        }
    };

    /** The recorder's light, while it films. */
    private final BroadcastReceiver recorder = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { torchChanged(); }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        torch = Torch.of(c);
        chose = torch.leftMs();
        page = new LivePage(c, getString(R.string.mini_app_torch_title), () -> OverlayNavUtil.dismiss(requireActivity()));
        page.setId(R.id.torch_page);
        look = new TorchView(c);
        look.setId(R.id.torch_page_torch);
        look.setClickable(true);
        look.setFocusable(true);
        look.setOnClickListener(v -> torch.toggle());
        page.stage.addView(look);
        said = LivePage.glass(c, "", false);
        said.setId(R.id.torch_page_said);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = SheetKit.dp(c, 10);
        page.stage.addView(said, lp);

        Choice how = new Choice("flashlight_on", getString(R.string.torch_page_how), () -> getString(HOW[torch.how()]), b -> {
            b.chips(words(HOW), torch.how(), torch::how);
            b.say(getString(HOW_SAYS[torch.how()]));
        }).id(R.id.torch_page_how);
        Choice after = new Choice("timer", getString(R.string.torch_page_after), this::after, this::times).id(R.id.torch_page_after);
        page.tiles(new int[]{2}, how, after);
        page.row(new WhichLamp(c).row(c));
        page.open(how);
        View screen = SheetKit.pillButton(c, getString(R.string.torch_page_screen), true, v -> white = ScreenLight.show(requireActivity()));
        screen.setId(R.id.torch_page_screen);
        SheetKit.label(screen, getString(R.string.mini_app_torch_screen_desc));
        page.foot(screen);
        return page;
    }

    @Override public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        super.onViewCreated(v, state);
        getParentFragmentManager().setFragmentResultListener(ASK_MINUTES, getViewLifecycleOwner(),
                (k, b) -> set((long) b.getInt(NumberInputBottomSheetFragment.RESULT_NUMBER) * M));
        getParentFragmentManager().setFragmentResultListener(ASK_SECONDS, getViewLifecycleOwner(),
                (k, b) -> set((long) b.getInt(NumberInputBottomSheetFragment.RESULT_NUMBER) * S));
    }

    @Override public void onStart() {
        super.onStart();
        torch.listen(this);
        ContextCompat.registerReceiver(requireContext(), recorder, new IntentFilter(Constants.BROADCAST_ON_TORCH_STATE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED);
        torchChanged();
        main.post(ticking);
    }

    @Override public void onStop() {
        main.removeCallbacks(ticking);
        torch.forget(this);
        requireContext().unregisterReceiver(recorder);
        super.onStop();
    }

    @Override public void onDestroyView() {
        if (white != null) white.dismiss();
        super.onDestroyView();
    }

    private List<String> words(int[] of) {
        List<String> out = new ArrayList<>();
        for (int w : of) out.add(getString(w));
        return out;
    }

    // ── when it goes off ──────────────────────────────────────────────────────

    private String after() {
        long left = torch.leftMs();
        if (left == 0) return getString(R.string.torch_page_stays);
        for (int i = 0; i < AFTER.length; i++) if (!torch.isOn() && AFTER[i] == left) return getString(AFTER_WORDS[i]);
        return DateUtils.formatElapsedTime((left + 999) / S);
    }

    private void times(Body b) {
        List<String> words = words(AFTER_WORDS);
        words.add(getString(R.string.torch_page_minutes));
        words.add(getString(R.string.torch_page_seconds));
        int at = -1;
        long now = torch.leftMs() == 0 ? 0 : chose;
        for (int i = 0; i < AFTER.length; i++) if (AFTER[i] == now) at = i;
        b.chips(words, at, i -> {
            if (i < AFTER.length) set(AFTER[i]);
            else if (i == AFTER.length) ask(ASK_MINUTES, R.string.torch_page_minutes_ask, 24 * 60, chose / M);
            else ask(ASK_SECONDS, R.string.torch_page_seconds_ask, 3600, chose / S);
        });
        b.say(getString(R.string.torch_page_after_says));
    }

    private void ask(String key, int title, int most, long now) {
        NumberInputBottomSheetFragment.newInstance(getString(title), 1, most, (int) Math.max(1, Math.min(most, now)), "1 - " + most,
                0, most, "", "", key).show(getParentFragmentManager(), key);
    }

    private void set(long ms) {
        chose = ms;
        torch.offAfter(ms);
    }

    // ── how it stands ──────────────────────────────────────────────────────────

    @Override public void torchChanged() {
        if (page == null || !isAdded()) return;
        look.lit(torch.isLit(), torch.how() == Torch.SOS && torch.isOn());
        String now = torch.isOn() + " " + torch.how() + " " + (torch.leftMs() > 0);
        if (!now.equals(was)) {            // SOS calls at every blink: the choices stay as they are
            was = now;
            page.refresh();
        }
        say();
    }

    private void say() {
        boolean on = torch.isOn();
        long left = torch.leftMs();
        String words = !torch.any() ? getString(R.string.torch_page_none)
                : !on ? getString(R.string.torch_tap_to_enable)
                : left == 0 ? getString(R.string.torch_page_on)
                : getString(R.string.torch_page_on_until, DateUtils.formatElapsedTime((left + 999) / S));
        if (words.contentEquals(said.getText())) return;
        said.setText(words);
        look.setContentDescription(getString(R.string.mini_app_torch_title) + ". " + words);
        TextView value = page.findViewById(R.id.torch_page_after) instanceof ViewGroup
                ? (TextView) ((ViewGroup) page.findViewById(R.id.torch_page_after)).getChildAt(0) : null;
        if (value != null) value.setText(after());
    }
}
