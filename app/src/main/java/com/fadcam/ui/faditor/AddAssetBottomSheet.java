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
 * Material bottom sheet for choosing an asset type to add (image or video).
 * Follows the same design pattern as FlipPickerBottomSheet / CropPickerBottomSheet.
 */
public class AddAssetBottomSheet extends BottomSheetDialogFragment {

    /** Callback when user picks an asset type. */
    public interface Callback {
        /**
         * Called when the user selects image or video.
         *
         * @param isImage true for image, false for video
         */
        void onAssetTypeSelected(boolean isImage);

        /**
         * Called when the user picks "Black clip" — a solid-black still on the SPINE, for a
         * title card, a deliberate pause, or a black intro/outro. Default no-op so existing
         * callers compile unchanged.
         */
        default void onBlankClipSelected() { }

        /** Avatar build, Studio reuse item 6: a Solid colour clip (a key colour behind a character, a backdrop). */
        default void onSolidColourSelected() { }

        /** Avatar build, slice 2: a character from Avatar Studio, dropped at the playhead with its take and voice. */
        default void onCharacterSelected() { }

        /** Called when the user selects audio. */
        void onAudioSelected();

        /** GEN-1: a tone or noise of its own on a sound lane. */
        default void onToneSelected() { }

        /**
         * Called when the user picks "Add image as new layer" — imports a still
         * image onto a brand-new floating layer track above the master (the
         * reliable, button-driven cross-layer path). Default no-op so existing
         * callers compile unchanged.
         */
        default void onImageAsNewLayerSelected() { }

        /**
         * Called when the user picks "Paste picture": a picture copied in another app goes in as a new layer
         * (the second of the three ways in: Files, Paste, Share). Default no-op.
         */
        default void onPastePictureSelected() { }

        /** The "Add image" row: opens the three ways in ({@link AddImageSheet}). Default no-op. */
        default void onAddImageSelected() { }

        /** "Add image", then Generate: ask Joybot for a picture. Default no-op. */
        default void onGeneratePictureSelected() { }

        /** "Add image", then Paint on this frame in JoyBrush (DOOR-4): it comes back as a new layer. Default no-op. */
        default void onPaintFrameSelected() { }

        /**
         * Called when the user picks "Video overlay (PiP)" — a floating video
         * layer over the master track (M-COMP-2). Default no-op so existing
         * callers compile unchanged.
         */
        default void onOverlayVideoSelected() { }

        /**
         * Called when the user picks "AI slide" — the copy-a-prompt / paste-HTML
         * flow for AI-authored animated slides. Default no-op so existing
         * callers compile unchanged.
         */
        default void onGeneratedSlideSelected() { }

        /** DOC-1j: a Markdown or text document from the Joy Creator folder, on the video. */
        default void onDocumentSelected() { }

        /**
         * Called when the user picks "Sprite" — opens the same sprite palette the Sprites tool
         * opens (place a cell or a saved animation, load or make a sheet from there).
         */
        default void onSpriteSelected() { }

        /**
         * Called when the user picks "FX Adjustment Layer" — an empty container in the lanes
         * whose effects transform everything BENEATH it, as distinct from adjusting one object.
         *
         * <p>It belongs here, in Add, because it is a thing you ADD to the timeline. It was
         * previously reachable only through the Adjust tool, which is where nobody looked: the
         * owner went to Add, did not find it, and only found the feature by guessing at a
         * toolbar icon. Default no-op so existing callers compile unchanged.</p>
         */
        default void onAdjustmentLayerSelected() { }

        /**
         * B5.U — record voiceover against playback (punch-in). Add is where people go to
         * add things, and 27 carousel tools are already too many, so this lives here
         * beside "Audio". Default no-op.
         */
        default void onVoiceoverRecordSelected() { }

        /** P073: speak typed words into a voiceover with the phone's own voice. Default no-op. */
        default void onVoiceoverFromTextSelected() { }

        /**
         * SPEC_20260829_QUICK_WINS S1: Image as clip (timeline segment — rare).
         * Promoted Image (overlay) lives in the toolbox (<=2 taps); this is the demoted
         * spine path. Reuses the SAME {@code newImageClip} payload as {@code onAssetTypeSelected(true)}
         * used to, but that path now routes through the internal picker in overlay mode,
         * so this callback is the clip-specific one. Default no-op for back-compat.
         */
        default void onImageAsClipSelected() { }
    }

    @Nullable
    private Callback callback;

    /**
     * Create a new AddAssetBottomSheet instance.
     *
     * @return a new instance
     */
    public static AddAssetBottomSheet newInstance() {
        return new AddAssetBottomSheet();
    }

    /**
     * Set the callback for asset type selection.
     *
     * @param callback the callback to notify
     */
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
        // E6 (bug hunt 11-15): Android rebuilt the editor (unfolding the Fold, a dark-mode
        // switch, a font-size change) and restored this sheet without its owner, so every
        // button would do nothing. Close it; the person opens it again from the editor.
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
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(requireContext(), 16));

        root.addView(SheetKit.header(requireContext(),
                getString(R.string.faditor_add_asset_title), null).view);

        // Video row -- primary spine addition (video is still a spine clip; image-as-clip
        // is the rare case and is demoted to the bottom section -- see bottom of sheet).
        root.addView(createOptionRow(
                getString(R.string.faditor_add_asset_video), "videocam",
                () -> { if (callback != null) callback.onAssetTypeSelected(false); }));

        // Add image -- one door (owner 09-24): Generate, Paste, Files. Each lands on a new floating layer.
        root.addView(createOptionRow(
                getString(R.string.studio_addimage_row), "add_photo_alternate",
                () -> { if (callback != null) callback.onAddImageSelected(); },
                getString(R.string.studio_addimage_row_hover)));

        // Black clip -- a spine still with no picture (title card / pause). Kept here
        // because it IS a spine segment, same machinery as image-as-clip, but it is its
        // own concept (JoyRaptor: "having it be part of image").
        root.addView(createOptionRow(
                getString(R.string.studio_sheet_add_black_clip), "crop_din",
                () -> { if (callback != null) callback.onBlankClipSelected(); }));

        // Solid colour -- the same kind of spine still in any colour (a key colour to remove later, a backdrop).
        root.addView(createOptionRow(
                getString(R.string.ava_studio_solid_row), "palette",
                () -> { if (callback != null) callback.onSolidColourSelected(); },
                getString(R.string.ava_studio_solid_row_hover)));

        // Overlay video (PiP) row — feature-flagged with M-COMP-2.
        if (com.fadcam.ui.faditor.compositor.OverlayVideoPreviewView.LIVE_PIP) {
            root.addView(createOptionRow(
                    getString(R.string.faditor_add_asset_pip), "picture_in_picture",
                    () -> { if (callback != null) callback.onOverlayVideoSelected(); }));
        }

        // Sprite row -- the owner looked here for sprites and thought they were lost. Same door as
        // the Sprites tool (the palette); nothing new is built behind it.
        root.addView(createOptionRow(
                getString(R.string.studio_addasset_sprite), "directions_run",
                () -> { if (callback != null) callback.onSpriteSelected(); },
                getString(R.string.studio_addasset_sprite_hover)));

        // A character from Avatar Studio (the new room's format): its standing picture, its take, its voice.
        root.addView(createOptionRow(
                getString(R.string.ava_studio_character_row), "face",
                () -> { if (callback != null) callback.onCharacterSelected(); },
                getString(R.string.ava_studio_character_row_hover)));

        // Audio row
        root.addView(createOptionRow(
                getString(R.string.faditor_add_asset_audio), "music_note",
                () -> { if (callback != null) callback.onAudioSelected(); }));

        // GEN-1: a sound the app makes itself, beside picking one
        root.addView(createOptionRow(
                getString(R.string.gen1_add_row), "show_chart",
                () -> { if (callback != null) callback.onToneSelected(); },
                getString(R.string.gen1_add_hover)));

        // B5.U — record voiceover against playback (punch-in). Add is where
        // people go to add things; NO new carousel tool (27 already too many).
        root.addView(createOptionRow(
                getString(R.string.studio_sheet_add_voiceover), "mic",
                () -> { if (callback != null) callback.onVoiceoverRecordSelected(); }));

        // P073: voiceover from typed words, beside recording one
        root.addView(createOptionRow(
                getString(R.string.voiceover_text_row), "record_voice_over",
                () -> { if (callback != null) callback.onVoiceoverFromTextSelected(); }));

        // DOC-1j: a document from the folder on the video, its scroll keyed.
        root.addView(createOptionRow(
                getString(R.string.doc_studio_add_row), "description",
                () -> { if (callback != null) callback.onDocumentSelected(); },
                getString(R.string.doc_studio_add_row_hover)));

        // AI slide row — copy-a-prompt / paste-HTML animated slide flow.
        root.addView(createOptionRow(
                getString(R.string.studio_addasset_ai_slide), "auto_awesome",
                () -> { if (callback != null) callback.onGeneratedSlideSelected(); }));

        // FX adjustment layer — an empty container that grades everything beneath it.
        root.addView(createOptionRow(
                getString(R.string.studio_addasset_fx_layer), "auto_fix_high",
                () -> { if (callback != null) callback.onAdjustmentLayerSelected(); }));

        // -- Demoted: Image as clip (spine segment) -- SPEC_20260829_QUICK_WINS S1 --
        // The RARE path: inserting a picture as its own segment of the spine. Promoted
        // Image (overlay) lives in the toolbox (<=2 taps, beside Add); this stays reachable
        // but is deliberately last and visually de-emphasized. Long-press on the toolbox
        // Image button will also offer this same callback (same code path, no duplicate).
        root.addView(SheetKit.divider(requireContext()));
        root.addView(SheetKit.sectionLabel(requireContext(), getString(R.string.studio_sheet_add_more_segments), 0));

        root.addView(createOptionRow(
                getString(R.string.studio_sheet_add_image_as_clip,
                        getString(R.string.faditor_add_asset_image)),
                "image",
                () -> { if (callback != null) callback.onImageAsClipSelected(); }));

        NestedScrollView scroll = new NestedScrollView(requireContext());
        scroll.setFillViewport(true);
        scroll.addView(root);
        return SheetKit.fitNavBar(scroll);
    }

    /**
     * An option row: glyph, label, chevron. Tapping runs {@code onClick} then closes the sheet.
     */
    private View createOptionRow(String label, String icon, @NonNull Runnable onClick) {
        return createOptionRow(label, icon, onClick, label);
    }

    /** As above, with its own hover label (tooltip and spoken description) when the row's words are not enough. */
    private View createOptionRow(String label, String icon, @NonNull Runnable onClick, String hover) {
        View row = SheetKit.row(requireContext(), icon, label, false, SheetKit.Trail.CHEVRON, v -> {
            onClick.run();
            dismiss();
        }).view;
        SheetKit.label(row, hover);
        return row;
    }
}
