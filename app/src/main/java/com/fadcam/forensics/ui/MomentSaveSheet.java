package com.fadcam.forensics.ui;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/** Where the chosen pictures go: a copy in Downloads, the pictures themselves there, or a folder of one's own. */
public final class MomentSaveSheet extends BottomSheetDialogFragment {

    interface Keeper {
        void toDownloads(boolean move);
        void toFolder();
    }

    @Override
    public int getTheme() { return R.style.CustomBottomSheetDialogTheme; }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle state) {
        Dialog dialog = super.onCreateDialog(state);
        SheetKit.install(dialog, null);
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(c, 16));
        SheetKit.Header header = SheetKit.header(c, getString(R.string.detect_do_save_tip), null);
        header.addTrailing(SheetKit.closeButton(c, this::dismiss));
        root.addView(header.view);
        String where = "Downloads/" + Constants.PUBLIC_FOLDER_NAME;
        root.addView(way(c, "content_copy", R.string.detect_save_copy, getString(R.string.detect_save_copy_note, where), k -> k.toDownloads(false)));
        root.addView(way(c, "drive_file_move", R.string.detect_save_move, getString(R.string.detect_save_move_note, where), k -> k.toDownloads(true)));
        root.addView(way(c, "folder_open", R.string.detect_save_folder, getString(R.string.detect_save_folder_note), Keeper::toFolder));
        return SheetKit.fitNavBar(root);
    }

    private interface Way { void go(@NonNull Keeper k); }

    private View way(Context c, String sign, int title, String note, Way way) {
        LinearLayout row = SheetKit.detailRow(c, sign, Studio.INK_DIM, getString(title), note, null, true);
        row.setOnClickListener(v -> {
            Keeper k = getParentFragment() instanceof Keeper ? (Keeper) getParentFragment() : null;
            dismiss();
            if (k != null) way.go(k);
        });
        return row;
    }
}
