package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.JoybotFiles;
import com.fadcam.ui.faditor.ai.joybot.JoybotPictures;
import com.fadcam.ui.faditor.sprite.SpriteClipGif;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.SpriteSheetRenderer;

import java.io.ByteArrayInputStream;

/**
 * BOT4-e (12-09): a sprite sheet's animation as a moving GIF in the Library, made by SpriteLab's own "Send as GIF"
 * encoder ({@link SpriteClipGif}), so Joybot can hand a clip on (share_item) or check it without opening SpriteLab.
 */
final class SpriteGifActions {
    private SpriteGifActions() { }

    private static final String FAMILY = "sprite gif";

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(ActionSpec.of("sprite_to_gif", "Save a sprite animation as a GIF")
                .help("Makes a moving GIF of one of a sprite sheet's animations, drawn exactly as Sprite Lab's \"Send as GIF\""
                        + " draws it (slicing, background key, alignment; see-through stays see-through), and keeps it in the"
                        + " Library. animation: a saved animation by name, or the sheet's cell words (\"walk\", \"blink x2, smile\")."
                        + " Nothing in the project changes. Then share_item sends it on.")
                .wing("STUDIO", FAMILY).effect(Effect.READ)
                .where("Sprite Lab › an animation › Send as GIF")
                .id("sheet", "sprite sheet", true, "Which sprite sheet: its id, or its name")
                .text("animation", true, "A saved animation on that sheet, or its cell words")
                .text("name", false, "The GIF's name (default: the animation's name)")
                .build(), SpriteGifActions::toGif);
    }

    @NonNull
    private static ActionResult toGif(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        SpriteSheet sheet = SpriteVideoActions.sheetRef(ctx, a.str("sheet"));
        SpriteSheet.Preset clip = SpriteVideoActions.presetRef(sheet, a.str("animation"));
        if (clip.frames == null || clip.frames.isEmpty()) throw new ActionError("The animation \"" + clip.name + "\" has no frames.");
        SpriteSheetRenderer renderer = SpriteSheetRenderer.loadForFilm(ctx.app, sheet, 512);
        if (renderer == null) {
            throw new ActionError("The picture of the sprite sheet \"" + sheet.getName() + "\" can't be opened (moved or deleted?).");
        }
        byte[] gif;
        try {
            gif = SpriteClipGif.encode(renderer, clip, sheet.getFps());
        } catch (OutOfMemoryError e) {
            throw new ActionError("That animation is too big to make into a GIF on this phone.");
        }
        if (gif.length == 0) throw new ActionError("The animation \"" + clip.name + "\" has no frames to draw.");
        String name = a.has("name") && !a.str("name").trim().isEmpty() ? a.str("name").trim() : clip.name;
        JoybotPictures.Saved saved;
        try {
            saved = JoybotFiles.keep(ctx.app, ctx.projectId, new ByteArrayInputStream(gif), name, "gif", "GIF");
        } catch (JoybotPictures.Problem p) {
            throw new ActionError(p.getMessage());
        }
        int n = clip.frames.size();
        return ActionResult.unchanged("Made a GIF of “" + clip.name + "” (" + n + (n == 1 ? " frame" : " frames") + ") and kept it as "
                + saved.where() + ", " + (gif.length + 1023) / 1024 + " KB. The project is unchanged.");
    }
}
