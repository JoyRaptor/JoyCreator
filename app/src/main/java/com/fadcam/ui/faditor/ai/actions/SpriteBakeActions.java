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
                .param("with", ActionSpec.Type.STRING_LIST, false, "Other sheets to put into the same new one, after this one (ids or names)")
                .build(), SpriteBakeActions::bake);

        r.add(ActionSpec.of("export_sprite_frames", "Save a sprite sheet's cells as separate pictures")
                .help("Writes every cell that isn't hidden as its own numbered PNG, see-through and lined up, into a folder of its own in"
                        + " the project, as Sprite Lab's \"Numbered frames\" does. The sheet stays as it is.")
                .wing("STUDIO", FAMILY).effect(Effect.READ)
                .where("Sprite Lab › Bake › Numbered frames")
                .id("sheet", "sprite sheet", true, "Which sprite sheet: its id, or its name")
                .param("with", ActionSpec.Type.STRING_LIST, false, "Other sheets whose cells follow in the same folder")
                .choice("fit", false, "How each frame is sized (default art)", java.util.Arrays.asList("art", "cell", "fill"))
                .build(), SpriteBakeActions::frames);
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
        List<SpriteSheet> sheets = sheets(ctx, a, sheet);
        List<SpriteSheetRenderer> renderers = new ArrayList<>();
        List<SpriteBaker.Source> sources = open(ctx, sheets, 0.12f, renderers);
        int cells = 0, had = 0;
        boolean reduced = false;
        for (SpriteBaker.Source s : sources) {
            cells += s.cells.size();
            had += s.sheet.getPresets().size();
        }
        for (SpriteSheetRenderer r : renderers) reduced |= r.isReduced();
        String names = names(sheets);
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
            if (result == null) for (SpriteSheetRenderer r : renderers) r.recycle();
        }

        String name = a.has("name") && !a.str("name").trim().isEmpty() ? a.str("name").trim() : sheet.getName() + " baked";
        SpriteSheet made = SpriteBaker.describe(sources, result, name, android.net.Uri.fromFile(written).toString());
        Bitmap bmp = result.bitmap;
        int w = bmp.getWidth(), h = bmp.getHeight();
        bmp.recycle();
        for (SpriteSheetRenderer r : renderers) r.recycle();
        int lost = had - made.getPresets().size();
        ctx.project.getSpriteSheets().add(made);
        com.fadcam.ui.faditor.ai.joybot.his.HisLog.words("baked sheet", made.getName(), made.getId());

        int anims = made.getPresets().size();
        StringBuilder sum = new StringBuilder("Baked ").append(names).append(" into a new sheet “").append(made.getName())
                .append("” (").append(cells).append(cells == 1 ? " cell, " : " cells, ").append(result.cols).append('×')
                .append(result.rows).append(" grid, ").append(w).append('×').append(h).append(" px, ").append(anims)
                .append(anims == 1 ? " animation" : " animations").append(sheets.size() == 1 ? "). The original is unchanged." : "). The originals are unchanged.");
        if (lost > 0) sum.append(' ').append(lost).append(lost == 1 ? " animation" : " animations")
                .append(" could not come across: they use cells the bake leaves out.");
        if (reduced) sum.append(" It was made smaller than the original to fit the phone's memory.");
        return ActionResult.changed(sum.toString(), Collections.singletonList(made.getId()));
    }

    /** The sheet, and those named in {@code with} after it. */
    @NonNull
    private static List<SpriteSheet> sheets(@NonNull StudioCtx ctx, @NonNull Args a, @NonNull SpriteSheet first) throws ActionError {
        java.util.LinkedHashSet<SpriteSheet> l = new java.util.LinkedHashSet<>();
        l.add(first);
        for (String w : a.list("with")) l.add(SpriteVideoActions.sheetRef(ctx, w));
        return new ArrayList<>(l);
    }

    @NonNull
    private static String names(@NonNull List<SpriteSheet> sheets) {
        List<String> l = new ArrayList<>();
        for (SpriteSheet s : sheets) l.add("“" + s.getName() + "”");
        return String.join(", ", l);
    }

    /** Every sheet's picture at export size; {@code opened} is the caller's to let go. Refuses, with all let go, when one can't be used. */
    @NonNull
    private static List<SpriteBaker.Source> open(@NonNull StudioCtx ctx, @NonNull List<SpriteSheet> sheets, float share, @NonNull List<SpriteSheetRenderer> opened) throws ActionError {
        List<SpriteBaker.Source> out = new ArrayList<>();
        String no = null;
        for (SpriteSheet s : sheets) {
            List<Integer> cells = new ArrayList<>(SpriteBaker.framesToBake(s));
            SpriteSheetRenderer r = cells.isEmpty() ? null : SpriteSheetRenderer.loadForExport(ctx.app, s, share / sheets.size());
            if (r == null) {
                no = cells.isEmpty() ? "The sprite sheet \"" + s.getName() + "\" has no cells to bake (all hidden?)."
                        : "The picture of the sprite sheet \"" + s.getName() + "\" can't be opened (moved or deleted?).";
                break;
            }
            opened.add(r);
            out.add(new SpriteBaker.Source(s, r, cells));
        }
        if (no == null) return out;
        for (SpriteSheetRenderer r : opened) r.recycle();
        throw new ActionError(no);
    }

    @NonNull
    private static ActionResult frames(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        SpriteSheet sheet = SpriteVideoActions.sheetRef(ctx, a.str("sheet"));
        SpriteBaker.Options opt = new SpriteBaker.Options();
        opt.fit = fitOf(a.has("fit") ? a.str("fit") : "art");
        List<SpriteSheet> sheets = sheets(ctx, a, sheet);
        List<SpriteSheetRenderer> renderers = new ArrayList<>();
        List<SpriteBaker.Source> sources = open(ctx, sheets, 0.3f, renderers);
        File assets = new File(new ProjectStorage(ctx.app).projectDir(ctx.projectId), "assets");
        SpriteBaker.Frames f;
        try {
            if (!assets.exists() && !assets.mkdirs()) throw new ActionError("Couldn't make the project's assets folder.");
            f = SpriteBaker.writeFrames(sources, opt, assets, safeBase(sheet.getName()));
        } catch (OutOfMemoryError e) {
            throw new ActionError("Those cells are too big to write on this phone. Nothing was changed.");
        } finally {
            for (SpriteSheetRenderer r : renderers) r.recycle();
        }
        File dir = f.dir;
        if (f.failed || dir == null) throw new ActionError("Couldn't save the pictures (is the phone full?). Nothing was changed.");
        com.fadcam.ui.faditor.ai.joybot.his.AppUndo.did("pictures of " + names(sheets), () -> inside(dir), () -> {
            File[] l = dir.listFiles();                              // (only what was just written: the folder is new, and as it was left)
            if (l != null) for (File x : l) x.delete();
            if (!dir.delete()) throw new java.io.IOException("The pictures couldn't be taken away.");
            return "Those pictures are gone again.";
        });
        return ActionResult.unchanged("Saved " + f.written + (f.written == 1 ? " picture" : " pictures") + " of " + names(sheets) + " in the project's folder \"" + dir.getName() + "\".");
    }

    /** The folder's files with their sizes and times: whether anybody touched it since. */
    @NonNull
    private static String inside(@NonNull File dir) {
        File[] l = dir.listFiles();
        if (l == null) return "gone";
        java.util.Arrays.sort(l);
        StringBuilder b = new StringBuilder();
        for (File f : l) b.append(f.getName()).append(' ').append(f.length()).append('@').append(f.lastModified()).append('\n');
        return b.toString();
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
