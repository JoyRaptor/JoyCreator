package com.fadcam.ui.faditor.ai.actions;

import android.graphics.Bitmap;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteBaker;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.SpriteSheetRenderer;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * BOT4-e (12-10): SpriteLab's Bake, for Joybot. One sheet flattened into a NEW sheet in the same project: one picture,
 * one grid, the background key made see-through and each cell's alignment drawn in, its animations carried across.
 * Every pixel comes from {@link SpriteBaker} (SpriteLab's own bake, which draws through the preview's renderer), so what
 * Joybot bakes is what SpriteLab's Bake button would make. The original sheet is never changed.
 */
final class SpriteBakeActions {
    private SpriteBakeActions() { }

    private static final String FAMILY = "sprite bake";

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(ActionSpec.of("bake_sprite_sheet", "Bake a sprite sheet into a clean new one")
                .help("Flattens a sprite sheet into a NEW sheet in this project, as Sprite Lab's Bake does: the background"
                        + " colour key becomes see-through, each cell's nudges and alignment are drawn in, hidden cells are"
                        + " left out, and its animations come across. Use it before sending a sheet to another app or after"
                        + " keying out a background. fit: \"art\" (default: each cell sized to the drawing), \"cell\" (keep"
                        + " the cell size) or \"fill\" (fill each cell, cropping what does not fit). The original stays as it is.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT)
                .where("Sprite Lab › Bake")
                .id("sheet", "sprite sheet", true, "Which sprite sheet: its id, or its name")
                .choice("fit", false, "How each frame is sized into its baked cell", java.util.Arrays.asList("art", "cell", "fill"))
                .number("columns", false, "Cells per row in the baked sheet (1 to 64, default 8)", 1.0, 64.0)
                .text("name", false, "The new sheet's name (default: the sheet's name + \" baked\")")
                .build(), SpriteBakeActions::bake);
    }

    @NonNull
    private static ActionResult bake(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        SpriteSheet sheet = SpriteVideoActions.sheetRef(ctx, a.str("sheet"));
        SpriteBaker.Options opt = new SpriteBaker.Options();
        opt.fit = fitOf(a.has("fit") ? a.str("fit") : "art");
        if (a.has("columns")) {
            Double cv = a.num("columns");
            double c = cv == null ? 8 : cv;
            if (c < 1 || c > 64 || c != Math.floor(c)) throw new ActionError("columns must be a whole number from 1 to 64.");
            opt.cols = (int) c;
        }
        List<Integer> cells = new ArrayList<>(SpriteBaker.framesToBake(sheet));
        if (cells.isEmpty()) throw new ActionError("The sprite sheet \"" + sheet.getName() + "\" has no cells to bake (all hidden?).");

        SpriteSheetRenderer renderer = SpriteSheetRenderer.loadForExport(ctx.app, sheet, 0.12f);
        if (renderer == null) {
            throw new ActionError("The picture of the sprite sheet \"" + sheet.getName() + "\" can't be opened (moved or deleted?).");
        }
        List<SpriteBaker.Source> sources = Collections.singletonList(new SpriteBaker.Source(sheet, renderer, cells));
        File assets = new File(new ProjectStorage(ctx.app).projectDir(ctx.projectId), "assets");
        SpriteBaker.Result result = null;
        File written;
        try {
            if (!assets.exists() && !assets.mkdirs()) throw new ActionError("Couldn't make the project's assets folder.");
            result = SpriteBaker.bake(sources, opt);
            if (result == null) throw new ActionError("There was nothing to bake on \"" + sheet.getName() + "\".");
            File img = new File(assets, safeBase(sheet.getName()) + "-baked-" + System.currentTimeMillis() + ".png");
            written = SpriteBaker.write(result.bitmap, img, false, 92);
            if (written == null) throw new ActionError("Couldn't save the baked picture (is the phone full?). Nothing was changed.");
        } catch (OutOfMemoryError e) {
            throw new ActionError("That sheet is too big to bake on this phone. Nothing was changed.");
        } finally {
            if (result == null) renderer.recycle();
        }

        String name = a.has("name") && !a.str("name").trim().isEmpty() ? a.str("name").trim() : sheet.getName() + " baked";
        SpriteSheet made = SpriteBaker.describe(sources, result, name, android.net.Uri.fromFile(written).toString());
        Bitmap bmp = result.bitmap;
        int w = bmp.getWidth(), h = bmp.getHeight();
        boolean reduced = renderer.isReduced();
        bmp.recycle();
        renderer.recycle();
        int lost = sheet.getPresets().size() - made.getPresets().size();
        ctx.project.getSpriteSheets().add(made);

        int anims = made.getPresets().size();
        StringBuilder sum = new StringBuilder("Baked “").append(sheet.getName()).append("” into a new sheet “").append(made.getName())
                .append("” (").append(cells.size()).append(cells.size() == 1 ? " cell, " : " cells, ").append(result.cols).append('×')
                .append(result.rows).append(" grid, ").append(w).append('×').append(h).append(" px, ").append(anims)
                .append(anims == 1 ? " animation" : " animations").append("). The original is unchanged.");
        if (lost > 0) sum.append(' ').append(lost).append(lost == 1 ? " animation" : " animations")
                .append(" could not come across: they use cells the bake leaves out.");
        if (reduced) sum.append(" It was made smaller than the original to fit the phone's memory.");
        return ActionResult.changed(sum.toString(), Collections.singletonList(made.getId()));
    }

    @NonNull
    static SpriteBaker.Fit fitOf(@NonNull String fit) throws ActionError {
        switch (fit.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "art": case "content": case "": return SpriteBaker.Fit.CONTENT;
            case "cell": return SpriteBaker.Fit.CELL;
            case "fill": return SpriteBaker.Fit.FILL;
            default: throw new ActionError("fit must be art, cell or fill.");   // the registry refuses other words first
        }
    }

    /** A file-name-safe stem of a sheet's name (letters, digits, - and _), never empty. */
    @NonNull
    private static String safeBase(@NonNull String name) {
        String s = name.replaceAll("[^A-Za-z0-9_-]+", "-").replaceAll("^-+|-+$", "");
        if (s.length() > 40) s = s.substring(0, 40);
        return s.isEmpty() ? "sheet" : s;
    }
}
