package com.fadcam.forensics.ui;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.google.android.material.sidesheet.SideSheetDialog;

public class LabSidebarFragment extends DialogFragment {

    private static final String ARG_RESULT_KEY = "result_key";

    public static LabSidebarFragment newInstance(String resultKey) {
        LabSidebarFragment fragment = new LabSidebarFragment();
        Bundle args = new Bundle();
        args.putString(ARG_RESULT_KEY, resultKey);
        fragment.setArguments(args);
        return fragment;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        SideSheetDialog dialog = new SideSheetDialog(requireContext());
        if (dialog.getWindow() != null) {
            android.view.Window window = dialog.getWindow();
            window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            View decor = window.getDecorView();
            if (decor instanceof ViewGroup) {
                ((ViewGroup) decor).setPadding(0, 0, 0, 0);
                decor.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            }
        }
        
        // Use setOnShowListener to clear any Material Components backgrounds after dialog is shown
        dialog.setOnShowListener(d -> {
            android.view.View container = dialog.findViewById(android.R.id.content);
            if (container != null && container instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) container;
                clearMaterialBackgrounds(group);
            }
        });
        
        return dialog;
    }
    
    private void clearMaterialBackgrounds(ViewGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            // Skip the actual content (ScrollView with our gradient drawable)
            if (child.getId() != R.id.lab_sidebar_root_scroll) {
                child.setBackgroundColor(android.graphics.Color.TRANSPARENT);
                if (child instanceof ViewGroup) {
                    clearMaterialBackgrounds((ViewGroup) child);
                }
            }
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_lab_sidebar, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        String resultKey = getArguments() != null ? getArguments().getString(ARG_RESULT_KEY, "lab_sidebar_result") : "lab_sidebar_result";

        View close = view.findViewById(R.id.lab_sidebar_close_btn);
        if (close != null) {
            close.setOnClickListener(v -> dismiss());
        }

        bindAction(view, R.id.row_lab_export, resultKey, "open_export");
        bindAction(view, R.id.row_lab_info, resultKey, "open_info");
        bindAction(view, R.id.row_lab_insights, resultKey, "open_insights");
        bindAction(view, R.id.row_lab_clip_style, resultKey, "open_clip_style");
        bindAction(view, R.id.row_lab_tape_style, resultKey, "open_tape_style");

        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(requireContext());
        bindTick(view, R.id.row_lab_hide_thumbnails, R.id.row_lab_hide_thumbnails_tick,
                prefs.isLabHideThumbnailsEnabled(), checked -> {
                    prefs.setLabHideThumbnailsEnabled(checked);
                    send(resultKey, "hide_thumbnails_toggled", checked);
                });
        boolean pinboard = prefs.sharedPreferences.getBoolean(ForensicsGalleryAdapter.PREF_PINBOARD, false);
        showPinboardChoices(view, pinboard);
        bindTick(view, R.id.row_lab_pinboard, R.id.row_lab_pinboard_tick, pinboard, checked -> {
            prefs.sharedPreferences.edit().putBoolean(ForensicsGalleryAdapter.PREF_PINBOARD, checked).apply();
            showPinboardChoices(view, checked);
            send(resultKey, "pinboard_toggled", checked);
        });
        // Added 12-29: the way back to Joy Creator's own pages. Unticked, this side menu closes and the next menu is ours.
        bindTick(view, R.id.row_lab_classic_pages, R.id.row_lab_classic_pages_tick, DetectChoice.classicPages(requireContext()), checked -> {
            DetectChoice.setClassicPages(requireContext(), checked);
            if (!checked) dismiss();
        });
    }

    private interface Ticked {
        void changed(boolean checked);
    }

    /** A settings row with a tick box: the whole row ticks it. */
    private void bindTick(@NonNull View root, int rowId, int tickId, boolean on, @NonNull Ticked after) {
        CompoundButton tick = root.findViewById(tickId);
        View row = root.findViewById(rowId);
        if (tick == null || row == null) {
            return;
        }
        tick.setChecked(on);
        tick.setOnCheckedChangeListener((button, checked) -> after.changed(checked));
        row.setOnClickListener(v -> tick.toggle());
    }

    /** Clip and tape only mean something on the pinboard. */
    private void showPinboardChoices(@NonNull View root, boolean pinboard) {
        int[] ids = {R.id.row_lab_clip_style, R.id.row_lab_tape_style,
                R.id.divider_lab_clip_style, R.id.divider_lab_tape_style};
        for (int id : ids) {
            View v = root.findViewById(id);
            if (v != null) {
                v.setVisibility(pinboard ? View.VISIBLE : View.GONE);
            }
        }
    }

    private void send(@NonNull String resultKey, @NonNull String action, boolean checked) {
        Bundle out = new Bundle();
        out.putString("action", action);
        out.putBoolean("checked", checked);
        getParentFragmentManager().setFragmentResult(resultKey, out);
    }

    private void bindAction(@NonNull View root, int rowId, @NonNull String resultKey, @NonNull String action) {
        View row = root.findViewById(rowId);
        if (row == null) {
            return;
        }
        row.setOnClickListener(v -> {
            Bundle out = new Bundle();
            out.putString("action", action);
            getParentFragmentManager().setFragmentResult(resultKey, out);
            dismiss();
        });
    }

    @Override
    public int getTheme() {
        return R.style.CustomSideSheetDialogTheme;
    }
}
