package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.SpriteFrameArgs;
import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.his.HisLog;
import com.fadcam.ui.faditor.avatar.AvatarRig;
import com.fadcam.ui.faditor.avatar.SheetRig;
import com.fadcam.ui.faditor.sprite.CellNaming;
import com.fadcam.ui.faditor.sprite.SpriteGridDetector;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.SpriteSheetRenderer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What Sprite Lab does to a whole sheet, for Joybot (R-SP1, R-SP2): cut it again, put cells in another order, copy names and
 * alignment, take a sheet out of the project, make a character of it. One request is one Undo.
 */
final class SpriteSheetActions {
    private SpriteSheetActions() { }

    private static final String FAMILY = "sprites";

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(ActionSpec.of("slice_sprite_sheet", "Cut a sprite sheet into cells again")
                .help("Cuts the sheet's picture into cells: find=true reads the grid off the empty gaps in the picture by itself; or give"
                        + " cols and rows. Cutting again numbers the cells anew. When the sheet has animations it asks the person first:"
                        + " pass the question on, and call again with confirmed=true only once they say yes. (set_sprite_grid sets"
                        + " margins and speed.)")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Sprite Lab › Slice › Auto, Columns, Rows")
                .id("sheet", "sprite sheet", true, "Which sprite sheet: its id, or its name")
                .flag("find", false, "true: find the grid by itself")
                .number("cols", false, "Columns", 1.0, 256.0)
                .number("rows", false, "Rows", 1.0, 256.0)
                .flag("confirmed", false, "true once the person said yes")
                .build(), SpriteSheetActions::slice);

        r.add(ActionSpec.of("order_sprite_cells", "Swap or move cells of a sprite sheet")
                .help("Puts a drawing in another place on the sheet, its name, alignment and mouth shape with it. swap: the two change"
                        + " places. move: it goes in there and those between shuffle along. reset: every drawing back where the picture"
                        + " has it. Animations play places, so they show the new drawing there.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Sprite Lab › Cells › Swap, Move")
                .id("sheet", "sprite sheet", true, "Which sprite sheet: its id, or its name")
                .choice("how", true, "swap, move or reset", Arrays.asList("swap", "move", "reset"))
                .text("cell", false, "The cell (number from 0, or its name)")
                .text("to", false, "The other cell, or the place it goes to")
                .build(), SpriteSheetActions::order);

        r.add(ActionSpec.of("copy_sprite_cells", "Copy cell names or alignment")
                .help("names: this sheet's cell names go to other sheets of the project, by cell number; a cell that has a name keeps it."
                        + " alignment: one cell's nudge, size and turn go to other cells of the same sheet.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Sprite Lab › Names › Copy to…, and Align › Copy to all")
                .id("sheet", "sprite sheet", true, "The sheet to copy from: its id, or its name")
                .choice("what", true, "names or alignment", Arrays.asList("names", "alignment"))
                .param("to_sheets", ActionSpec.Type.STRING_LIST, false, "names: which sheets (default: every other one)")
                .text("from_cell", false, "alignment: the cell to copy (number from 0, or its name)")
                .param("to_cells", ActionSpec.Type.STRING_LIST, false, "alignment: which cells (default: all)")
                .build(), SpriteSheetActions::copy);

        r.add(ActionSpec.of("remove_sprite_sheet", "Take a sprite sheet out of the project")
                .help("Takes a sheet, its names, alignment and animations out of this project; the picture's file stays. One that a sprite or"
                        + " a character uses can't go. It asks the person first; undo puts the sheet back.")
                .wing("STUDIO", FAMILY).effect(Effect.DESTRUCTIVE).where("Sprite Lab › Sheets › Remove")
                .id("sheet", "sprite sheet", true, "Which sprite sheet: its id, or its name")
                .flag("confirmed", false, "true once the person said yes")
                .build(), SpriteSheetActions::remove);

        r.add(ActionSpec.of("build_sprite_rig", "Make a character from a sprite sheet")
                .help("Makes a character in this project whose mouth uses the sheet's mouth shapes, as Sprite Lab's \"Build a rig\" does."
                        + " The sheet needs at least one mouth shape first (set_sprite_options). Avatar Studio opens it to finish it.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Sprite Lab › Mouth › Build a rig")
                .id("sheet", "sprite sheet", true, "Which sprite sheet: its id, or its name")
                .text("name", false, "The character's name (default: the sheet's)")
                .build(), SpriteSheetActions::rig);
    }

    private static ActionResult slice(StudioCtx ctx, Args a) throws ActionError {
        SpriteSheet s = SpriteVideoActions.sheetRef(ctx, a.str("sheet"));
        if (s.isSequence()) throw new ActionError("“" + s.getName() + "” is a row of separate pictures: there is nothing to cut.");
        boolean find = Boolean.TRUE.equals(a.bool("find"));
        if (find == (a.has("cols") || a.has("rows"))) throw new ActionError("Give find=true, or cols and rows: one of the two.");
        SpriteSheet cut = SpriteSheet.fromJson(s.toJson());
        if (find) find(ctx, cut);
        else cut.setGrid(whole(a, "cols", s.getCols()), whole(a, "rows", s.getRows()));
        String grid = cut.getCols() + " across and " + cut.getRows() + " down";
        boolean anew = cut.getCols() != s.getCols() || cut.getRows() != s.getRows();
        if (!anew && cut.getMarginX() == s.getMarginX() && cut.getMarginY() == s.getMarginY() && cut.getSpacingX() == s.getSpacingX() && cut.getSpacingY() == s.getSpacingY()) {
            return ActionResult.unchanged("“" + s.getName() + "” is cut that way already: " + grid + ".");
        }
        int anims = s.getPresets().size(), lost = 0;
        if (anew && anims > 0) {
            VisLabLookFiles.askedFirst(a, "sprite-slice:" + s.getId() + ":" + grid, s.getName(), "Cut “" + s.getName() + "” into " + grid + "? Its cells get new numbers, so its "
                    + (anims == 1 ? "animation" : anims + " animations") + " may show other drawings. Undo brings it all back.");
        }
        s.setGrid(cut.getCols(), cut.getRows());
        s.setMargins(cut.getMarginX(), cut.getMarginY());
        s.setSpacing(cut.getSpacingX(), cut.getSpacingY());
        for (int p = anims - 1; p >= 0; p--) {                   // cells this grid no longer has, as the room drops them
            SpriteSheet.Preset pr = s.getPresets().get(p);
            for (int i = pr.frames.size() - 1; i >= 0; i--) {
                if (pr.frames.get(i) < s.cellCount()) continue;
                pr.frames.remove(i);
                if (i < pr.weights.size()) pr.weights.remove(i);
                lost++;
            }
            if (pr.frames.isEmpty()) s.getPresets().remove(p);
        }
        HisLog.words("grid change", s.getName(), s.getId());
        return done("“" + s.getName() + "” is cut into " + s.cellCount() + " cells: " + grid + "."
                + (lost == 0 ? "" : " " + lost + (lost == 1 ? " frame" : " frames") + " of its animations pointed at cells that are gone, and went with them."), s);
    }

    private static int whole(Args a, String key, int now) throws ActionError {
        if (!a.has(key)) return now;
        double v = a.num(key);
        if (v != Math.floor(v)) throw new ActionError(key + " must be a whole number.");
        return (int) v;
    }

    private static void find(StudioCtx ctx, SpriteSheet s) throws ActionError {
        SpriteSheetRenderer r = SpriteSheetRenderer.loadForExport(ctx.app, s, 0.12f);
        if (r == null) throw new ActionError("The picture of “" + s.getName() + "” can't be opened (moved or deleted?).");
        try {
            android.graphics.Bitmap b = r.getBitmap();
            SpriteGridDetector.Result g = SpriteGridDetector.detect(b, s.getBgKeyColor());
            if (g == null) throw new ActionError("I see no clear gaps between the drawings on “" + s.getName() + "”. How many are there across and down?");
            float x = r.sourceWidth() / (float) Math.max(1, b.getWidth()), y = r.sourceHeight() / (float) Math.max(1, b.getHeight());
            s.setGrid(g.cols, g.rows);
            s.setMargins(Math.round(g.marginX * x), Math.round(g.marginY * y));
            s.setSpacing(Math.round(g.spacingX * x), Math.round(g.spacingY * y));
        } finally {
            r.recycle();
        }
    }

    private static int cell(SpriteSheet s, String ref, String which) throws ActionError {
        if (ref == null || ref.trim().isEmpty()) throw new ActionError("Say which cell: " + which + ".");
        SpriteFrameArgs.Result f = SpriteFrameArgs.parse(new org.json.JSONArray(Collections.singletonList(ref.trim())), s);
        if (!f.ok()) throw new ActionError(f.error);
        if (f.frames.size() != 1) throw new ActionError("“" + ref + "” is more than one cell: give one, by its number.");
        return f.frames.get(0);
    }

    private static ActionResult order(StudioCtx ctx, Args a) throws ActionError {
        SpriteSheet s = SpriteVideoActions.sheetRef(ctx, a.str("sheet"));
        String how = a.str("how");
        if (how.equals("reset")) {
            if (!s.hasCustomOrder()) return ActionResult.unchanged("Every drawing on “" + s.getName() + "” is in its own place already.");
            s.resetOrder();
            HisLog.words("cell order change", s.getName(), s.getId());
            return done("Every drawing on “" + s.getName() + "” is back in its own place.", s);
        }
        if (s.isSequence()) throw new ActionError("“" + s.getName() + "” is a row of separate pictures: edit_sequence puts those in order.");
        int from = cell(s, a.str("cell"), "cell"), to = cell(s, a.str("to"), "to");
        if (from == to) return ActionResult.unchanged("That is the same cell. Nothing changed.");
        if (how.equals("swap")) s.swapCells(from, to);
        else s.moveCell(from, to);
        HisLog.words("cell order change", s.getName(), s.getId());
        return done(how.equals("swap") ? "Cells " + from + " and " + to + " of “" + s.getName() + "” changed places."
                : "The drawing in cell " + from + " of “" + s.getName() + "” is in cell " + to + " now; those between moved along.", s);
    }

    private static ActionResult copy(StudioCtx ctx, Args a) throws ActionError {
        SpriteSheet s = SpriteVideoActions.sheetRef(ctx, a.str("sheet"));
        if (a.str("what").equals("alignment")) {
            int from = cell(s, a.str("from_cell"), "from_cell");
            SpriteSheet.CellXf xf = s.cellTransform(from);
            Set<Integer> to = new LinkedHashSet<>();
            List<String> want = a.list("to_cells");
            if (want.isEmpty() || want.size() == 1 && want.get(0).trim().equalsIgnoreCase("all")) {
                for (int i = 0; i < s.cellCount(); i++) to.add(i);
            } else {
                SpriteFrameArgs.Result f = SpriteFrameArgs.parse(new org.json.JSONArray(want), s);
                if (!f.ok()) throw new ActionError(f.error);
                to.addAll(f.frames);
            }
            int n = 0;
            for (int c : to) {
                SpriteSheet.CellXf now = s.cellTransform(c);
                if (c == from || same(now, xf)) continue;
                s.setCellTransform(c, xf == null ? null : xf.copy());
                n++;
            }
            if (n == 0) return ActionResult.unchanged("Those cells sit like cell " + from + " already.");
            HisLog.words("alignment change", s.getName(), s.getId());
            return done(n + (n == 1 ? " cell" : " cells") + " of “" + s.getName() + "” sit like cell " + from + " now.", s);
        }
        List<SpriteSheet> to = new ArrayList<>();
        List<String> want = a.list("to_sheets");
        if (want.isEmpty()) to.addAll(ctx.project.getSpriteSheets());
        else for (String w : want) to.add(SpriteVideoActions.sheetRef(ctx, w));
        to.remove(s);
        if (to.isEmpty()) throw new ActionError("There's no other sprite sheet in this project to copy the names to.");
        int names = 0;
        List<String> ids = new ArrayList<>(), on = new ArrayList<>();
        for (SpriteSheet o : to) {
            int n = CellNaming.copyNames(s, o, false);
            if (n == 0) continue;
            names += n;
            ids.add(o.getId());
            on.add("“" + o.getName() + "”");
        }
        if (names == 0) return ActionResult.unchanged("Nothing to copy: “" + s.getName() + "” has no names those cells don't have.");
        HisLog.words("cell name change", ids.size() == 1 ? on.get(0).replaceAll("[“”]", "") : ids.size() + " sheets", ids.get(0));
        return ActionResult.changed("Copied " + names + (names == 1 ? " name" : " names") + " to " + String.join(", ", on) + ".", ids);
    }

    private static boolean same(SpriteSheet.CellXf a, SpriteSheet.CellXf b) {
        SpriteSheet.CellXf x = a == null ? new SpriteSheet.CellXf() : a, y = b == null ? new SpriteSheet.CellXf() : b;
        return x.dx == y.dx && x.dy == y.dy && x.scale == y.scale && x.rot == y.rot;
    }

    private static ActionResult remove(StudioCtx ctx, Args a) throws ActionError {
        SpriteSheet s = SpriteVideoActions.sheetRef(ctx, a.str("sheet"));
        int used = 0;
        for (SpriteOverlayItem o : ctx.project.getTimeline().getSpriteOverlays()) if (s.getId().equals(o.getSheetId())) used++;
        if (used > 0) throw new ActionError(used + (used == 1 ? " sprite" : " sprites") + " on the video " + (used == 1 ? "uses" : "use") + " “" + s.getName() + "”, so it has to stay.");
        for (AvatarRig r : ctx.project.getAvatarRigs()) {
            for (AvatarRig.Part p : r.getParts()) if (s.getId().equals(p.sheetId)) throw new ActionError("The character “" + r.getName() + "” is drawn from “" + s.getName() + "”, so it has to stay.");
        }
        VisLabLookFiles.askedFirst(a, "sprite-sheet:" + s.getId(), s.getName(), "Take the sprite sheet “" + s.getName() + "” out of this project? Its names, alignment and animations go with it; Undo brings it back.");
        ctx.project.getSpriteSheets().remove(s);
        HisLog.words("sheet delete", s.getName(), s.getId());
        return done("“" + s.getName() + "” is out of the project.", s);
    }

    private static ActionResult rig(StudioCtx ctx, Args a) throws ActionError {
        SpriteSheet s = SpriteVideoActions.sheetRef(ctx, a.str("sheet"));
        if (!SheetRig.isReady(s)) throw new ActionError("“" + s.getName() + "” has no mouth shapes yet: say which cells are which sounds first (set_sprite_options).");
        AvatarRig r = SheetRig.build(s, a.has("name") ? a.str("name") : s.getName());
        ctx.project.getAvatarRigs().add(r);
        HisLog.words("character", r.getName(), r.getId());
        return ActionResult.changed("Made the character “" + r.getName() + "”; its mouth uses “" + s.getName() + "”.", Collections.singletonList(r.getId()));
    }

    private static ActionResult done(String said, SpriteSheet s) { return ActionResult.changed(said, Collections.singletonList(s.getId())); }
}
