package com.fadcam.ui.faditor;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.compositor.OverlayVideoPreviewView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Everything that can go on the timeline, as tiles in one view: its glyph over a short name, the full words on hover (W1-P115). */
public class AddAssetBottomSheet extends StudioSheet {

    /** What was picked. Only the first two have to be answered; the rest are for whoever offers them. */
    public interface Callback {
        /** A video from the phone (false), or a picture as a piece of the film (true). */
        void onAssetTypeSelected(boolean isImage);

        void onAudioSelected();

        /** A black still in the film itself: a title card, a pause, an opening. */
        default void onBlankClipSelected() { }

        /** One plain colour: a key colour behind a character, a backdrop. */
        default void onSolidColourSelected() { }

        /** A character from Avatar Studio, at the playhead with its take and voice. */
        default void onCharacterSelected() { }

        /** GEN-1: a tone or noise of its own on a sound lane. */
        default void onToneSelected() { }

        /** "Add image": opens the ways in ({@link AddImageSheet}), which answer with the five after this one. */
        default void onAddImageSelected() { }

        /** A picture from the phone, on a new layer over the film. */
        default void onImageAsNewLayerSelected() { }

        /** A picture of the person's own, from the Library. */
        default void onLibraryPictureSelected() { }

        /** A picture copied in another app. */
        default void onPastePictureSelected() { }

        /** A picture Joybot makes. */
        default void onGeneratePictureSelected() { }

        /** DOOR-4: this frame in JoyBrush, painted on, back as a new layer. */
        default void onPaintFrameSelected() { }

        /** A video floating over the film. */
        default void onOverlayVideoSelected() { }

        /** An animated slide: a prompt to copy, a page to paste. */
        default void onGeneratedSlideSelected() { }

        /** DOC-1j: a Markdown or text document from the Joy Creator folder. */
        default void onDocumentSelected() { }

        /** P122: a card with an article's main points and picture. */
        default void onWikipediaCardSelected() { }

        /** The Sprites tool's own palette. */
        default void onSpriteSelected() { }

        /** An empty layer whose effects change everything under it. Here because Add is where the owner looked for it. */
        default void onAdjustmentLayerSelected() { }

        /** B5.U: speak over the film while it plays. */
        default void onVoiceoverRecordSelected() { }

        /** P073: typed words spoken by the phone's own voice. */
        default void onVoiceoverFromTextSelected() { }

        /** A picture as its own piece of the film: rare, so its tile comes last. */
        default void onImageAsClipSelected() { }
    }

    @Nullable private Callback callback;
    private final List<View> tiles = new ArrayList<>();

    public static AddAssetBottomSheet newInstance() {
        return new AddAssetBottomSheet();
    }

    public void setCallback(@Nullable Callback callback) {
        this.callback = callback;
    }

    @Override
    protected boolean heard() {
        return callback != null;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle saved) {
        tiles.clear();
        tile("videocam", R.string.add_tile_video, getString(R.string.faditor_add_asset_video), c -> c.onAssetTypeSelected(false));
        tile("add_photo_alternate", R.string.add_tile_image,
                full(R.string.studio_addimage_row, R.string.studio_addimage_row_hover), Callback::onAddImageSelected);
        tile("crop_din", R.string.add_tile_black, getString(R.string.studio_sheet_add_black_clip), Callback::onBlankClipSelected);
        tile("palette", R.string.add_tile_colour,
                full(R.string.ava_studio_solid_row, R.string.ava_studio_solid_row_hover), Callback::onSolidColourSelected);
        if (OverlayVideoPreviewView.LIVE_PIP) {
            tile("picture_in_picture", R.string.add_tile_overlay, getString(R.string.faditor_add_asset_pip), Callback::onOverlayVideoSelected);
        }
        tile("directions_run", R.string.add_tile_sprite,
                full(R.string.studio_addasset_sprite, R.string.studio_addasset_sprite_hover), Callback::onSpriteSelected);
        tile("face", R.string.add_tile_character,
                full(R.string.ava_studio_character_row, R.string.ava_studio_character_row_hover), Callback::onCharacterSelected);
        tile("music_note", R.string.add_tile_music, getString(R.string.studio_add_music), Callback::onAudioSelected);
        tile("show_chart", R.string.add_tile_tone, full(R.string.gen1_add_row, R.string.gen1_add_hover), Callback::onToneSelected);
        tile("mic", R.string.add_tile_record, getString(R.string.studio_sheet_add_voiceover), Callback::onVoiceoverRecordSelected);
        tile("record_voice_over", R.string.add_tile_text_voice, getString(R.string.voiceover_text_row), Callback::onVoiceoverFromTextSelected);
        tile("description", R.string.add_tile_document,
                full(R.string.doc_studio_add_row, R.string.doc_studio_add_row_hover), Callback::onDocumentSelected);
        tile("article", R.string.wiki_card_title, full(R.string.wiki_card_title, R.string.wiki_card_start),
                Callback::onWikipediaCardSelected);
        tile("auto_awesome", R.string.add_tile_slide, getString(R.string.studio_addasset_ai_slide), Callback::onGeneratedSlideSelected);
        tile("auto_fix_high", R.string.add_tile_fx, getString(R.string.studio_addasset_fx_layer), Callback::onAdjustmentLayerSelected);
        tile("image", R.string.add_tile_image_clip,
                getString(R.string.studio_sheet_add_image_as_clip, getString(R.string.faditor_add_asset_image)), Callback::onImageAsClipSelected);

        LinearLayout all = titled(R.string.faditor_add_asset_title, null);
        all.setPadding(0, 0, 0, px(16));
        boolean wide = getResources().getConfiguration().screenWidthDp >= 600;
        all.addView(SheetTiles.grid(requireContext(), tiles, wide ? 5 : 3));
        return scrolling(all);
    }

    /** What a tile says in full: its whole name, then what it does. */
    private String full(int name, int what) {
        return getString(name) + ". " + getString(what);
    }

    private void tile(String glyph, int name, String full, Consumer<Callback> picked) {
        tiles.add(SheetTiles.tile(requireContext(), SheetTiles.glyph(requireContext(), glyph, false), getString(name), full, false, () -> {
            if (callback != null) picked.accept(callback);
            dismiss();
        }));
    }
}
