package com.fadcam.ui;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import androidx.core.content.ContextCompat;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.picker.OptionItem;
import com.fadcam.ui.picker.PickerBottomSheetFragment;

import java.util.ArrayList;

public class DigitalForensicsSettingsFragment extends Fragment implements com.fadcam.ui.size.ContentColumn.Page {

    private SharedPreferencesManager prefs;

    private TextView valueCaptureScope;
    private View motionLabBanner;
    private View rowCaptureScope;
    private View previewBox;
    private TextView previewLabel;
    private final Handler previewHandler = new Handler(Looper.getMainLooper());
    private int previewStep = 0;
    private final Runnable previewLoop = new Runnable() {
        @Override
        public void run() {
            animatePreviewStep();
            previewHandler.postDelayed(this, 1200L);
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_digital_forensics, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        prefs = SharedPreferencesManager.getInstance(requireContext());

        View back = view.findViewById(R.id.back_button);
        if (back != null) {
            androidx.appcompat.widget.TooltipCompat.setTooltipText(back, back.getContext().getString(R.string.back));
            back.setOnClickListener(v -> OverlayNavUtil.popLevel(requireActivity()));
        }

        valueCaptureScope = view.findViewById(R.id.value_df_capture_scope);
        motionLabBanner = view.findViewById(R.id.motion_lab_dependency_banner);
        rowCaptureScope = view.findViewById(R.id.row_df_capture_scope);
        previewBox = view.findViewById(R.id.forensics_preview_bbox);
        previewLabel = view.findViewById(R.id.forensics_preview_label);

        bindCurrentValues();
        wireListeners(view);
        startPreviewLoop();
    }

    @Override
    public void onResume() {
        super.onResume();
        bindCurrentValues();
        startPreviewLoop();
    }

    @Override
    public void onPause() {
        super.onPause();
        stopPreviewLoop();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        stopPreviewLoop();
        // Cancel running animations to prevent withEndAction from firing after view is destroyed
        if (previewBox != null) previewBox.animate().cancel();
        if (previewLabel != null) previewLabel.animate().cancel();
        // Null out view references to prevent handler callbacks from accessing stale views
        previewBox = null;
        previewLabel = null;
        valueCaptureScope = null;
        motionLabBanner = null;
        rowCaptureScope = null;
    }

    private void bindCurrentValues() {
        boolean evidenceEnabled = prefs.isDfEvidenceCollectionEnabled();
        valueCaptureScope.setText(scopeLabel(prefs.getDfCaptureScope()));
        if (rowCaptureScope != null) {
            rowCaptureScope.setEnabled(evidenceEnabled);
            rowCaptureScope.setAlpha(evidenceEnabled ? 1f : 0.45f);
        }
        boolean motionLabEnabled = prefs.isMotionModeEnabled();
        if (motionLabBanner != null) {
            motionLabBanner.setVisibility(motionLabEnabled ? View.GONE : View.VISIBLE);
        }
    }

    private String scopeLabel(@NonNull String scope) {
        switch (scope) {
            case "people":
                return getString(R.string.digital_forensics_scope_people);
            case "objects":
                return getString(R.string.digital_forensics_scope_objects);
            default:
                return getString(R.string.digital_forensics_scope_both);
        }
    }

    private void wireListeners(@NonNull View view) {
        bindTickRow(view, R.id.row_df_enabled, R.id.row_df_enabled_tick,
                prefs.isDigitalForensicsEnabled(), prefs::setDigitalForensicsEnabled);
        bindTickRow(view, R.id.row_df_overlay, R.id.row_df_overlay_tick,
                prefs.isDfOverlayEnabled(), prefs::setDfOverlayEnabled);
        bindTickRow(view, R.id.row_df_evidence_enabled, R.id.row_df_evidence_tick,
                prefs.isDfEvidenceCollectionEnabled(), prefs::setDfEvidenceCollectionEnabled);
        view.findViewById(R.id.row_df_capture_scope).setOnClickListener(v -> showScopePicker());
    }

    /** An on/off setting: its row and its tick box are one control. */
    private void bindTickRow(@NonNull View view, int rowId, int tickId, boolean on,
                             @NonNull java.util.function.Consumer<Boolean> save) {
        android.widget.CompoundButton tick = view.findViewById(tickId);
        tick.setOnCheckedChangeListener(null);
        tick.setChecked(on);
        tick.setOnCheckedChangeListener((button, checked) -> {
            save.accept(checked);
            bindCurrentValues();
        });
        view.findViewById(rowId).setOnClickListener(v -> tick.toggle());
    }

    private void showScopePicker() {
        String resultKey = "rk_df_scope";
        ArrayList<OptionItem> items = new ArrayList<>();
        items.add(new OptionItem("both", getString(R.string.digital_forensics_scope_both), getString(R.string.digital_forensics_scope_both_helper)));
        items.add(new OptionItem("people", getString(R.string.digital_forensics_scope_people), getString(R.string.digital_forensics_scope_people_helper)));
        items.add(new OptionItem("objects", getString(R.string.digital_forensics_scope_objects), getString(R.string.digital_forensics_scope_objects_helper)));

        PickerBottomSheetFragment sheet = PickerBottomSheetFragment.newInstance(
                getString(R.string.digital_forensics_capture_scope),
                items,
                prefs.getDfCaptureScope(),
                resultKey,
                getString(R.string.digital_forensics_scope_picker_helper)
        );
        getParentFragmentManager().setFragmentResultListener(resultKey, this, (key, bundle) -> {
            String selectedId = bundle.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID, prefs.getDfCaptureScope());
            prefs.setDfCaptureScope(selectedId);
            bindCurrentValues();
        });
        sheet.show(getParentFragmentManager(), resultKey + "_sheet");
    }

    private void startPreviewLoop() {
        stopPreviewLoop();
        previewHandler.post(previewLoop);
    }

    private void stopPreviewLoop() {
        previewHandler.removeCallbacks(previewLoop);
    }

    private void animatePreviewStep() {
        if (previewBox == null || previewLabel == null || !isAdded()) {
            return;
        }
        final float x;
        final float y;
        final float scale;
        final String label;
        final int color;
        switch (previewStep % 3) {
            case 1:
                x = dp(120);
                y = dp(24);
                scale = 0.86f;
                label = "PERSON 92%";
                color = ContextCompat.getColor(requireContext(), R.color.s_armed);
                break;
            case 2:
                x = dp(60);
                y = dp(78);
                scale = 0.96f;
                label = "VEHICLE 87%";
                color = ContextCompat.getColor(requireContext(), R.color.s_careful);
                break;
            default:
                x = dp(20);
                y = dp(36);
                scale = 1.0f;
                label = "PET 89%";
                color = ContextCompat.getColor(requireContext(), R.color.s_go);
                break;
        }
        previewStep++;
        previewLabel.setText(label);
        previewLabel.setBackgroundTintList(ColorStateList.valueOf(color));
        if (previewBox.getBackground() instanceof GradientDrawable) {
            ((GradientDrawable) previewBox.getBackground()).setStroke((int) dp(2), color);
        }
        previewBox.animate()
                .translationX(x)
                .translationY(y)
                .scaleX(scale)
                .scaleY(scale)
                .setDuration(460L)
                .start();
        previewLabel.animate()
                .translationX(x)
                .translationY(y - dp(22))
                .alpha(0.25f)
                .setDuration(150L)
                .withEndAction(() -> {
                    if (previewLabel != null) {
                        previewLabel.animate().alpha(1f).setDuration(220L).start();
                    }
                })
                .start();
    }

    private float dp(int value) {
        return value * requireContext().getResources().getDisplayMetrics().density;
    }

}
