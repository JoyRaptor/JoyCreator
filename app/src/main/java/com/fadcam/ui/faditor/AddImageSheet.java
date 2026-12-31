package com.fadcam.ui.faditor;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

import com.fadcam.R;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/** "Add image": take one from the Library, make one with Joybot, paint on this frame in JoyBrush, paste a copied one, or pick files. Each lands as a new layer. */
public class AddImageSheet extends BottomSheetDialogFragment {

    @Nullable private AddAssetBottomSheet.Callback callback;

    public void setCallback(@Nullable AddAssetBottomSheet.Callback callback) {
        this.callback = callback;
    }

    @Override
    public int getTheme() {
        return R.style.CustomBottomSheetDialogTheme;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        // Rebuilt by Android without its owner (screen change): every row would do nothing, so close.
        if (savedInstanceState != null && callback == null) {
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (isAdded()) dismissAllowingStateLoss();
            });
        }
        SheetKit.install(dialog, null);
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(requireContext(), 16));
        root.addView(SheetKit.header(requireContext(), getString(R.string.studio_addimage_title), null).view);
        for (AddImageChoice choice : AddImageChoice.values()) {
            switch (choice) {
                case LIBRARY:
                    root.addView(row("photo_library", R.string.library_title,
                            R.string.studio_addimage_library_hover, () -> {
                                if (callback != null) callback.onLibraryPictureSelected();
                            }));
                    break;
                case GENERATE:
                    root.addView(row("auto_awesome", R.string.studio_addimage_generate,
                            R.string.studio_addimage_generate_hover, () -> {
                                if (callback != null) callback.onGeneratePictureSelected();
                            }));
                    break;
                case PAINT:
                    root.addView(row("brush", R.string.studio_addimage_paint,
                            R.string.studio_addimage_paint_hover, () -> {
                                if (callback != null) callback.onPaintFrameSelected();
                            }));
                    break;
                case PASTE:
                    root.addView(row("content_paste", R.string.studio_addasset_paste_picture,
                            R.string.studio_addasset_paste_picture_hover, () -> {
                                if (callback != null) callback.onPastePictureSelected();
                            }));
                    break;
                case FILES:
                    root.addView(row("folder_open", R.string.studio_addimage_files,
                            R.string.studio_sheet_add_image_layer, () -> {
                                if (callback != null) callback.onImageAsNewLayerSelected();
                            }));
                    break;
            }
        }
        NestedScrollView scroll = new NestedScrollView(requireContext());
        scroll.setFillViewport(true);
        scroll.addView(root);
        return SheetKit.fitNavBar(scroll);
    }

    private View row(String icon, int label, int hover, @NonNull Runnable onClick) {
        View row = SheetKit.row(requireContext(), icon, getString(label), false, SheetKit.Trail.CHEVRON, v -> {
            onClick.run();
            dismiss();
        }).view;
        SheetKit.label(row, getString(hover));
        return row;
    }
}
