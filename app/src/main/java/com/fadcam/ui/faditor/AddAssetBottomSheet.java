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

        /** P122: a card with an article's main points and picture. */
        default void onWikipediaCardSelected() { }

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

        // Every choice in view as a tile: its glyph over a short name, the full words on hover (W1-P115, owner 12-23).
        java.util.List<View> tiles = new java.util.ArrayList<>();
        tiles.add(tile(getString(R.string.add_tile_video), getString(R.string.faditor_add_asset_video), "videocam",
                () -> { if (callback != null) callback.onAssetTypeSelected(false); }));
        // Add image: one door (owner 09-24): Generate, Paste, Files. Each lands on a new floating layer.
        tiles.add(tile(getString(R.string.add_tile_image), full(R.string.studio_addimage_row, R.string.studio_addimage_row_hover), "add_photo_alternate",
                () -> { if (callback != null) callback.onAddImageSelected(); }));
        tiles.add(tile(getString(R.string.add_tile_black), getString(R.string.studio_sheet_add_black_clip), "crop_din",
                () -> { if (callback != null) callback.onBlankClipSelected(); }));
        tiles.add(tile(getString(R.string.add_tile_colour), full(R.string.ava_studio_solid_row, R.string.ava_studio_solid_row_hover), "palette",
                () -> { if (callback != null) callback.onSolidColourSelected(); }));
        // Overlay video (PiP): feature-flagged with M-COMP-2.
        if (com.fadcam.ui.faditor.compositor.OverlayVideoPreviewView.LIVE_PIP) {
            tiles.add(tile(getString(R.string.add_tile_overlay), getString(R.string.faditor_add_asset_pip), "picture_in_picture",
                    () -> { if (callback != null) callback.onOverlayVideoSelected(); }));
        }
        tiles.add(tile(getString(R.string.add_tile_sprite), full(R.string.studio_addasset_sprite, R.string.studio_addasset_sprite_hover), "directions_run",
                () -> { if (callback != null) callback.onSpriteSelected(); }));
        tiles.add(tile(getString(R.string.add_tile_character), full(R.string.ava_studio_character_row, R.string.ava_studio_character_row_hover), "face",
                () -> { if (callback != null) callback.onCharacterSelected(); }));
        tiles.add(tile(getString(R.string.add_tile_music), getString(R.string.studio_add_music), "music_note",
                () -> { if (callback != null) callback.onAudioSelected(); }));
        tiles.add(tile(getString(R.string.add_tile_tone), full(R.string.gen1_add_row, R.string.gen1_add_hover), "show_chart",
                () -> { if (callback != null) callback.onToneSelected(); }));
        tiles.add(tile(getString(R.string.add_tile_record), getString(R.string.studio_sheet_add_voiceover), "mic",
                () -> { if (callback != null) callback.onVoiceoverRecordSelected(); }));
        tiles.add(tile(getString(R.string.add_tile_text_voice), getString(R.string.voiceover_text_row), "record_voice_over",
                () -> { if (callback != null) callback.onVoiceoverFromTextSelected(); }));
        tiles.add(tile(getString(R.string.add_tile_document), full(R.string.doc_studio_add_row, R.string.doc_studio_add_row_hover), "description",
                () -> { if (callback != null) callback.onDocumentSelected(); }));
        tiles.add(tile(getString(R.string.wiki_card_title), full(R.string.wiki_card_title, R.string.wiki_card_start), "article",
                () -> { if (callback != null) callback.onWikipediaCardSelected(); }));
        tiles.add(tile(getString(R.string.add_tile_slide), getString(R.string.studio_addasset_ai_slide), "auto_awesome",
                () -> { if (callback != null) callback.onGeneratedSlideSelected(); }));
        tiles.add(tile(getString(R.string.add_tile_fx), getString(R.string.studio_addasset_fx_layer), "auto_fix_high",
                () -> { if (callback != null) callback.onAdjustmentLayerSelected(); }));
        // The rare path, last: a picture as its own segment of the film (SPEC_20260829_QUICK_WINS S1).
        tiles.add(tile(getString(R.string.add_tile_image_clip),
                getString(R.string.studio_sheet_add_image_as_clip, getString(R.string.faditor_add_asset_image)), "image",
                () -> { if (callback != null) callback.onImageAsClipSelected(); }));
        root.addView(SheetTiles.grid(requireContext(), tiles,
                getResources().getConfiguration().screenWidthDp >= 600 ? 5 : 3));

        NestedScrollView scroll = new NestedScrollView(requireContext());
        scroll.setFillViewport(true);
        scroll.addView(root);
        return SheetKit.fitNavBar(scroll);
    }

    /** A tile's hover words: the choice's full name, then what it does. */
    private String full(int name, int what) {
        return getString(name) + ". " + getString(what);
    }

    /** One choice: tapping runs {@code onClick} then closes the sheet. */
    private View tile(String name, String full, String icon, @NonNull Runnable onClick) {
        return SheetTiles.tile(requireContext(), SheetTiles.glyph(requireContext(), icon, false), name, full, false, () -> {
            onClick.run();
            dismiss();
        });
    }
}
