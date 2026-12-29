package cc.joycreator.over;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.R;
import com.fadcam.gadgets.GadgetPrefs;
import com.fadcam.gadgets.GadgetSample;
import com.fadcam.gadgets.GadgetToggles;
import com.fadcam.ui.BaseFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.capture.FilmStage;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.livepage.LivePage;
import com.fadcam.ui.livepage.LivePage.Choice;
import com.fadcam.ui.type.Type;

/**
 * "Over the picture": the compass, sound meter, level and metal finder that stand on the camera picture and in the film.
 * The camera's own drawing shows them live at the top; the choices are the ones the old tool cards saved.
 */
public final class OverPicturePage extends BaseFragment implements FilmStage.Host {

    private FilmStage stage;
    private LivePage page;
    /** Ticked, and the phone said no to the microphone: the row says so until it says yes. */
    private boolean refused;

    private final ActivityResultLauncher<String> cameraAsk = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) LivePage.appSettings(requireContext());
                if (stage != null) stage.changed();
            });
    private final ActivityResultLauncher<String> micAsk = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), this::micAnswered);

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        page = new LivePage(c, getString(R.string.over_page_title), () -> OverlayNavUtil.dismiss(requireActivity()));
        page.setId(R.id.over_page);
        stage = FilmStage.nearTheTop(c, page.stage, this);
        // As they stand on the picture, from left to right.
        for (String gadget : GadgetPrefs.ALL) page.row(row(c, gadget));
        TextView back = new TextView(c);
        back.setText(R.string.over_page_back_here);
        back.setTextSize(12.5f);
        back.setTextColor(Studio.INK_DIM);
        back.setGravity(Gravity.CENTER);
        Type.body(back, Type.REGULAR);
        back.setPadding(SheetKit.dp(c, 16), 0, SheetKit.dp(c, 16), 0);
        page.foot(back);
        return page;
    }

    @Override public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        super.onViewCreated(v, state);
        stage.changed();
        page.refresh();
    }

    @Override public void onResume() {
        super.onResume();
        stage.show(true);
        page.refresh();         // the microphone may have been allowed in the phone's settings
    }

    @Override public void onPause() {
        stage.show(false);
        super.onPause();
    }

    @Override public void onPicked() {
        page.refresh();
    }

    @Override public void onAllow() {
        cameraAsk.launch(Manifest.permission.CAMERA);
    }

    // ── the rows ─────────────────────────────────────────────────────────────

    private Choice row(Context c, String gadget) {
        boolean can = GadgetSample.canRun(c, gadget);
        return Choice.tick("", getString(GadgetToggles.titleOf(gadget)), () -> about(gadget, can),
                () -> GadgetPrefs.isOn(requireContext(), gadget), on -> tick(gadget, on))
                .picture(new GadgetSample(c, gadget))
                .noBox(() -> !OverRule.box(GadgetPrefs.isOn(requireContext(), gadget), can))
                .id(id(gadget));
    }

    private CharSequence about(String gadget, boolean can) {
        boolean on = GadgetPrefs.isOn(requireContext(), gadget);
        if (!can) {
            String why = getString(GadgetPrefs.LEVEL.equals(gadget) ? R.string.over_page_no_level
                    : GadgetPrefs.METAL.equals(gadget) ? R.string.over_page_no_metal : R.string.over_page_no_compass);
            return on ? why + " " + getString(R.string.over_page_take_off) : why;
        }
        if (GadgetPrefs.SOUND_METER.equals(gadget)) {
            if (!mic() && (on || refused)) return getString(on ? R.string.over_page_mic_gone : R.string.over_page_mic_no);
            return getString(R.string.over_page_sound);
        }
        return getString(GadgetPrefs.COMPASS.equals(gadget) ? R.string.over_page_compass
                : GadgetPrefs.LEVEL.equals(gadget) ? R.string.over_page_level : R.string.over_page_metal);
    }

    private void tick(String gadget, boolean on) {
        if (on && GadgetPrefs.SOUND_METER.equals(gadget) && !mic()) {
            micAsk.launch(Manifest.permission.RECORD_AUDIO);        // ticked once the phone says yes
            return;
        }
        GadgetPrefs.setOn(requireContext(), gadget, on);            // the running picture and a running take follow at once
    }

    private void micAnswered(boolean granted) {
        if (getContext() == null) return;
        refused = !granted;
        if (granted) GadgetPrefs.setOn(requireContext(), GadgetPrefs.SOUND_METER, true);
        else JoyToast.warn(requireContext(), R.string.over_page_mic_no, JoyToast.LENGTH_LONG).show();
        if (page != null) page.refresh();
    }

    private boolean mic() {
        return ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private static int id(String gadget) {
        switch (gadget) {
            case GadgetPrefs.COMPASS: return R.id.over_page_compass;
            case GadgetPrefs.SOUND_METER: return R.id.over_page_sound;
            case GadgetPrefs.LEVEL: return R.id.over_page_level;
            default: return R.id.over_page_metal;
        }
    }
}
