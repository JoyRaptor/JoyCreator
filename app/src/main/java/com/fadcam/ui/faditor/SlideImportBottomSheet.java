package com.fadcam.ui.faditor;

import android.app.Dialog;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import androidx.core.widget.NestedScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import com.fadcam.R;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/**
 * Bottom sheet for the API-less AI-slide flow: copy a contract-teaching prompt
 * to hand any external chatbot, then bring the HTML it writes back in via paste
 * or file import. Both entries feed the same HTML→MP4 render pipeline as the
 * in-app {@code generate_slide} tool. Styled after {@link AddAssetBottomSheet}.
 */
public class SlideImportBottomSheet extends BottomSheetDialogFragment {

    /** Callback for the three slide-import actions. */
    public interface Callback {
        /** Copy the external-chatbot slide prompt to the clipboard. */
        void onCopyPrompt();

        /**
         * Import slide HTML from the clipboard.
         *
         * @param asObject true = an object on top of the video that moves and keys like any
         *                 other (W1-P023); false = a full-screen clip in the spine (the old way)
         */
        void onPasteHtml(boolean asObject);

        /** Import slide HTML from a picked file; {@code asObject} as for {@link #onPasteHtml}. */
        void onImportFile(boolean asObject);
    }

    /** Remembers the last "place it as" choice so the sheet opens the way it was left. */
    private static final String PREFS = "studio_slide_import";
    private static final String KEY_AS_OBJECT = "as_object";

    @Nullable
    private Callback callback;
    private boolean asObject;

    public static SlideImportBottomSheet newInstance() {
        return new SlideImportBottomSheet();
    }

    public void setCallback(@Nullable Callback callback) {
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
        SheetKit.install(dialog, null);
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(requireContext(), 16));

        root.addView(SheetKit.header(requireContext(), getString(R.string.studio_slideimport_title), null).view);

        root.addView(SheetKit.subtitle(requireContext(),
                getString(R.string.studio_slideimport_subtitle)));

        root.addView(createOptionRow(getString(R.string.studio_slideimport_copy_prompt), "content_copy",
                () -> { if (callback != null) callback.onCopyPrompt(); }));

        // Place it as: a full-screen clip (the old way, kept) or an object on top (W1-P023).
        final android.content.SharedPreferences prefs = requireContext()
                .getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE);
        asObject = prefs.getBoolean(KEY_AS_OBJECT, false);
        root.addView(SheetKit.subtitle(requireContext(), getString(R.string.studio_slideimport_place_as)));
        final SheetKit.Row[] place = new SheetKit.Row[2];
        View.OnClickListener pick = v -> {
            asObject = v == place[1].view;
            prefs.edit().putBoolean(KEY_AS_OBJECT, asObject).apply();
            SheetKit.paintRow(place[0], !asObject, true);
            SheetKit.paintRow(place[1], asObject, true);
        };
        place[0] = SheetKit.row(requireContext(), "movie", getString(R.string.studio_slideimport_as_clip),
                !asObject, SheetKit.Trail.CHECK, pick);
        place[1] = SheetKit.row(requireContext(), "layers", getString(R.string.studio_slideimport_as_object),
                asObject, SheetKit.Trail.CHECK, pick);
        root.addView(place[0].view);
        root.addView(place[1].view);

        root.addView(createOptionRow(getString(R.string.studio_slideimport_paste_html), "content_paste",
                () -> { if (callback != null) callback.onPasteHtml(asObject); }));

        root.addView(createOptionRow(getString(R.string.studio_slideimport_import_file), "upload_file",
                () -> { if (callback != null) callback.onImportFile(asObject); }));

        NestedScrollView scroll = new NestedScrollView(requireContext());
        scroll.setFillViewport(true);
        scroll.addView(root);
        return SheetKit.fitNavBar(scroll);
    }

    private View createOptionRow(String label, String icon, @NonNull Runnable onClick) {
        return SheetKit.row(requireContext(), icon, label, false, SheetKit.Trail.CHEVRON, v -> {
            onClick.run();
            dismiss();
        }).view;
    }
}
