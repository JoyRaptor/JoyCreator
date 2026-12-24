package com.fadcam.ui.livepage;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.fadcam.BuildConfig;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.PrivacyBlackActivity;
import com.fadcam.ui.SecuritySettingsFragment;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.livepage.LivePage.Body;
import com.fadcam.ui.livepage.LivePage.Choice;
import com.fadcam.ui.dialogkit.JoyToast;
import com.guardanis.applock.AppLock;
import com.guardanis.applock.dialogs.LockCreationDialogBuilder;
import com.guardanis.applock.dialogs.UnlockDialogBuilder;

import java.util.Arrays;

/** Who gets to see your films: the Library's PIN, the app switcher and the black screen (FR1-f). */
public final class LockPageFragment extends Fragment {
    private SharedPreferencesManager prefs;
    private LivePage page;
    private LockLook look;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        prefs = SharedPreferencesManager.getInstance(c);
        page = new LivePage(c, getString(R.string.lock_page_title), () -> OverlayNavUtil.dismiss(requireActivity()));
        page.setId(R.id.lock_page);
        look = new LockLook(c);
        look.setId(R.id.lock_page_look);
        page.stage.addView(look);
        choices(c);
        return page;
    }

    @Override public void onResume() {
        super.onResume();
        show(false);
    }

    private void show(boolean gently) {
        if (page == null || !isAdded()) return;
        look.set(prefs.isAppLockEnabled() && set(), prefs.isCloakRecentsEnabled(), gently);
        page.refresh();
    }

    /** There is a PIN. */
    private boolean set() {
        return AppLock.isEnrolled(requireContext());
    }

    // ── the choices ─────────────────────────────────────────────────────────

    private void choices(Context c) {
        page.section(getString(R.string.lock_page_films));
        page.row(Choice.tick("lock", getString(R.string.lock_page_lock), getString(R.string.lock_page_lock_hint),
                () -> prefs.isAppLockEnabled() && set(), this::lock).id(R.id.lock_page_lock));
        page.row(new Choice("pin", getString(R.string.lock_page_pin), () -> getString(R.string.lock_page_pin_set), this::pin)
                .id(R.id.lock_page_pin).shown(this::set));
        page.row(Choice.tick("visibility_off", getString(R.string.lock_page_hide), getString(R.string.lock_page_hide_hint),
                prefs::isCloakRecentsEnabled, this::hide).id(R.id.lock_page_hide));
        if (!BuildConfig.PLAY_BUILD) {              // SHOW-1: the black screen is left out of the Play build
            page.section(getString(R.string.lock_page_while));
            page.row(Choice.tick("dark_mode", getString(R.string.lock_page_black), getString(R.string.lock_page_black_hint),
                    prefs::isPrivacyBlackModeEnabled, prefs::setPrivacyBlackModeEnabled).id(R.id.lock_page_black));
            page.row(new Choice("logout", getString(R.string.lock_page_leave), this::leaves, this::leave)
                    .id(R.id.lock_page_leave).shown(prefs::isPrivacyBlackModeEnabled));
        }
        page.foot(SheetKit.pillButton(c, getString(R.string.camera_page_old), false,
                v -> OverlayNavUtil.show(requireActivity(), new SecuritySettingsFragment(), "SecuritySettingsFragment")));
    }

    private void lock(boolean on) {
        if (!set()) newPin();
        else known(on ? R.string.applock_verify_to_enable : R.string.applock_verify_to_disable, () -> prefs.setAppLockEnabled(on));
    }

    private void pin(Body b) {
        android.widget.LinearLayout two = new android.widget.LinearLayout(b.context());
        View change = SheetKit.pillButton(b.context(), getString(R.string.applock_change_pin), false,
                v -> known(R.string.applock_verify_to_change, this::newPin));
        change.setId(R.id.lock_page_change);
        View remove = SheetKit.pillButton(b.context(), getString(R.string.applock_remove_pin), false,
                v -> known(R.string.applock_verify_to_remove, () -> {
                    AppLock.getInstance(requireContext()).invalidateEnrollments();
                    prefs.setAppLockEnabled(false);
                    JoyToast.done(requireContext(), R.string.applock_pin_removed, JoyToast.LENGTH_SHORT).show();
                }));
        remove.setId(R.id.lock_page_remove);
        two.addView(change);
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(SheetKit.dp(b.context(), 8));
        two.addView(remove, lp);
        b.put(two);
        b.say(getString(R.string.lock_page_pin_hint));
    }

    /** Only somebody who knows the PIN may do that. */
    private void known(int why, Runnable then) {
        JoyToast.makeText(requireContext(), getString(why), JoyToast.LENGTH_SHORT).show();
        new UnlockDialogBuilder(requireActivity())
                .onUnlocked(() -> {
                    if (!isAdded()) return;
                    then.run();
                    show(true);
                })
                .onCanceled(() -> show(true))
                .show();
    }

    private void newPin() {
        new LockCreationDialogBuilder(requireActivity())
                .onCanceled(() -> show(true))
                .onLockCreated(() -> {
                    prefs.setAppLockEnabled(true);
                    if (!isAdded()) return;
                    JoyToast.done(requireContext(), R.string.applock_pin_created, JoyToast.LENGTH_SHORT).show();
                    show(true);
                })
                .show();
    }

    private void hide(boolean on) {
        prefs.setCloakRecentsEnabled(on);
        Activity a = requireActivity();
        if (a instanceof MainActivity) ((MainActivity) a).applyCloakPreferenceNow(on);
        show(true);
    }

    // ── the black screen ────────────────────────────────────────────────────

    private boolean[] ways() {
        return new boolean[]{prefs.isPrivacyBlackSwipeUpEnabled(), prefs.isPrivacyBlackTripleTapEnabled(), prefs.isPrivacyBlackLongPressEnabled()};
    }

    private String[] names() {
        return new String[]{getString(R.string.lock_page_swipe), getString(R.string.lock_page_taps), getString(R.string.lock_page_hold)};
    }

    private CharSequence leaves() {
        boolean[] on = ways();
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < on.length; i++) if (on[i]) s.append(s.length() == 0 ? "" : ", ").append(names()[i]);
        return s;
    }

    private void leave(Body b) {
        boolean[] on = ways();
        b.several(Arrays.asList(names()), on, i -> {
            int left = 0;
            for (boolean w : on) if (w) left++;
            if (on[i] && left == 1) {
                JoyToast.warn(requireContext(), R.string.privacy_black_min_one_method, JoyToast.LENGTH_SHORT).show();
                return;
            }
            if (i == 0) prefs.setPrivacyBlackSwipeUpEnabled(!on[0]);
            else if (i == 1) prefs.setPrivacyBlackTripleTapEnabled(!on[1]);
            else prefs.setPrivacyBlackLongPressEnabled(!on[2]);
        });
        b.say(getString(R.string.lock_page_leave_hint));
        View now = SheetKit.pillButton(b.context(), getString(R.string.lock_page_now), true,
                v -> startActivity(new Intent(requireContext(), PrivacyBlackActivity.class)));
        now.setId(R.id.lock_page_now);
        android.widget.LinearLayout line = new android.widget.LinearLayout(b.context());
        line.addView(now);
        b.put(line);
    }
}
