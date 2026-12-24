package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.SpriteFrameArgs;
import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.sprite.FrameTrack;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * What Sprite Lab's Clips, Cell and Align panels do to a sheet that already has work on it (12-24): change, rename or
 * delete a saved animation, hide a cell, nudge or straighten cells, name the sheet. Through the sheet's own model, so
 * the room, the timeline and the export read the same thing, and one request is one Undo.
 */
final class SpriteEditActions {
    private SpriteEditActions() { }

    private static final String FAMILY = "sprites";

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(ActionSpec.of("edit_sprite_animation", "Change a saved animation")
                .help("Changes an animation already saved on a sprite sheet: its name, how it repeats, its speed, or the"
                        + " cells it plays; or deletes it. Give only what changes. Never make a second animation to change"
                        + " the first. Deleting asks the person first.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Sprite Lab › Clips › Rename / retime")
                .id("sheet", "sprite sheet", true, "Which sprite sheet: its id, or its name")
                .text("animation", true, "Which animation: its name or id")
                .text("name", false, "Its new name")
                .choice("type", false, "How it repeats", Arrays.asList("loop", "pingpong", "once"))
                .number("fps", false, "Frames a second (0: the sheet's own)", 0.0, 120.0)
                .param("frames", ActionSpec.Type.STRING_LIST, false, "The cells it plays now, in order (numbers, names, ranges; \"smile x3\" holds one)")
                .flag("delete", false, "true: delete the animation")
                .flag("confirmed", false, "true once the person said yes to deleting")
                .build(), SpriteEditActions::animation);

        r.add(ActionSpec.of("edit_sprite_cells", "Hide, nudge or straighten cells")
                .help("On a sprite sheet: hides or shows cells (a hidden cell is left out of Bake), moves, scales or turns the drawing in"
                        + " them, or puts them back as drawn (reset). Give only what changes. To line drawings up by themselves"
                        + " use align_sprite_cells.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Sprite Lab › Align, and the cell's Enabled tick")
                .id("sheet", "sprite sheet", true, "Which sprite sheet: its id, or its name")
                .param("cells", ActionSpec.Type.STRING_LIST, true, "Which cells (numbers from 0, names, ranges), or \"all\"")
                .flag("shown", false, "false hides them, true shows them")
                .number("x", false, "Move right by this many of the picture's pixels, from where it was drawn (negative: left)", -4096.0, 4096.0)
                .number("y", false, "Move down, the same way (negative: up)", -4096.0, 4096.0)
                .number("scale", false, "Size, 1 = as drawn", 0.05, 20.0)
                .number("rotate", false, "Turn, in degrees clockwise", -360.0, 360.0)
                .flag("reset", false, "true: back to how they were drawn")
                .build(), SpriteEditActions::cells);

        r.add(ActionSpec.of("rename_sprite_sheet", "Rename a sprite sheet")
                .help("Gives a sprite sheet a new name in this project.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Sprite Lab › Sheets › Rename")
                .id("sheet", "sprite sheet", true, "Which sprite sheet: its id, or its name")
                .text("name", true, "The new name")
                .build(), (ctx, a) -> {
                    SpriteSheet s = SpriteVideoActions.sheetRef(ctx, a.str("sheet"));
                    String n = a.str("name").trim(), was = s.getName();
                    if (n.isEmpty()) throw new ActionError("What should the sheet be called?");
                    if (n.equals(was)) return ActionResult.unchanged("The sheet is already called “" + n + "”.");
                    s.setName(n);
                    return ActionResult.changed("The sheet “" + was + "” is called “" + n + "” now.", Collections.singletonList(s.getId()));
                });
    }

    @NonNull
    private static ActionResult animation(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        SpriteSheet s = SpriteVideoActions.sheetRef(ctx, a.str("sheet"));
        SpriteSheet.Preset p = saved(s, a.str("animation").trim());
        List<String> id = Collections.singletonList(s.getId());
        if (Boolean.TRUE.equals(a.bool("delete"))) {
            int used = 0;
            for (SpriteOverlayItem o : ctx.project.getTimeline().getSpriteOverlays()) {
                if (!s.getId().equals(o.getSheetId())) continue;
                for (FrameTrack.Key k : o.getFrameTrack().keys()) if (p.id.equals(k.presetId)) { used++; break; }
            }
            VisLabLookFiles.askedFirst(a, "sprite-animation:" + p.id, p.name, "Delete the animation " + p.name + "?"
                    + (used == 0 ? "" : " " + used + (used == 1 ? " sprite" : " sprites") + " on the video " + (used == 1 ? "plays" : "play") + " it.")
                    + " Undo brings it back.");
            s.getPresets().remove(p);
            return ActionResult.changed("Deleted the animation “" + p.name + "” from “" + s.getName() + "”.", id);
        }

        // Everything is read and checked before anything changes.
        String name = a.has("name") ? a.str("name").trim() : null;
        if (name != null && name.isEmpty()) throw new ActionError("What should the animation be called?");
        String type = a.has("type") ? a.str("type") : null;
        Double fps = a.num("fps");
        List<Integer> frames = null;
        if (a.has("frames")) {
            SpriteFrameArgs.Result f = SpriteFrameArgs.parse(new org.json.JSONArray(a.list("frames")), s);
            if (!f.ok()) throw new ActionError(f.error);
            frames = f.frames;
        }
        List<String> said = new ArrayList<>();
        String was = p.name;
        if (name != null && !name.equals(p.name)) { p.name = name; said.add("is called “" + name + "” now"); }
        if (type != null && !type.equals(p.type)) {
            p.type = type;
            said.add(type.equals("loop") ? "loops" : type.equals("once") ? "plays once" : "goes back and forth");
        }
        if (fps != null && Math.abs(fps - p.fps) > 0.001) {
            p.fps = fps.floatValue();
            said.add(p.fps > 0 ? "runs at " + new java.text.DecimalFormat("0.##", java.text.DecimalFormatSymbols.getInstance(Locale.ROOT)).format(p.fps) + " frames a second" : "runs at the sheet's speed");
        }
        if (frames != null && !(frames.equals(p.frames) && !p.hasWeights())) {
            p.frames.clear();
            p.frames.addAll(frames);
            p.weights.clear();
            said.add("plays " + frames.size() + (frames.size() == 1 ? " cell" : " cells"));
        }
        if (said.isEmpty()) return ActionResult.unchanged("The animation “" + was + "” is already like that. Nothing changed.");
        return ActionResult.changed("The animation “" + was + "” " + String.join(", ", said) + ".", id);
    }

    /** A saved animation by id or name; unlike place_sprite's words it never makes a new one out of cells. */
    @NonNull
    private static SpriteSheet.Preset saved(@NonNull SpriteSheet s, @NonNull String ref) throws ActionError {
        List<String> names = new ArrayList<>();
        List<SpriteSheet.Preset> same = new ArrayList<>(), part = new ArrayList<>();
        String want = ref.toLowerCase(Locale.ROOT);
        for (SpriteSheet.Preset p : s.getPresets()) {
            if (p.id.equals(ref)) return p;
            names.add(p.name);
            String n = p.name.toLowerCase(Locale.ROOT);
            if (n.equals(want)) same.add(p);
            else if (!want.isEmpty() && n.contains(want)) part.add(p);
        }
        List<SpriteSheet.Preset> hit = same.isEmpty() ? part : same;
        if (hit.size() == 1) return hit.get(0);
        if (names.isEmpty()) throw new ActionError("“" + s.getName() + "” has no saved animations yet.");
        if (hit.isEmpty()) throw new ActionError("“" + s.getName() + "” has no animation called “" + ref + "”. Its animations are: " + String.join(", ", names) + ".");
        StringBuilder b = new StringBuilder();
        for (SpriteSheet.Preset p : hit) b.append(b.length() == 0 ? "" : ", ").append(p.name).append(" (id ").append(p.id).append(", ").append(p.frames.size()).append(" cells)");
        throw new ActionError("More than one animation fits “" + ref + "”: " + b + ". Ask which one, then use its id.");
    }

    @NonNull
    private static ActionResult cells(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        SpriteSheet s = SpriteVideoActions.sheetRef(ctx, a.str("sheet"));
        List<Integer> cells = new ArrayList<>();
        List<String> want = a.list("cells");
        if (want.size() == 1 && want.get(0).trim().equalsIgnoreCase("all")) {
            for (int i = 0; i < s.cellCount(); i++) cells.add(i);
        } else {
            SpriteFrameArgs.Result f = SpriteFrameArgs.parse(new org.json.JSONArray(want), s);
            if (!f.ok()) throw new ActionError(f.error);
            for (int c : f.frames) if (!cells.contains(c)) cells.add(c);
        }
        Boolean shown = a.bool("shown");
        boolean reset = Boolean.TRUE.equals(a.bool("reset"));
        Double x = a.num("x"), y = a.num("y"), scale = a.num("scale"), turn = a.num("rotate");
        boolean moves = x != null || y != null || scale != null || turn != null;
        if (shown == null && !reset && !moves) throw new ActionError("Say what to change: shown, x, y, scale, rotate or reset.");
        int hid = 0, moved = 0;
        for (int c : cells) {
            SpriteSheet.Cell meta = s.cellAt(c);
            if (shown != null && (meta == null || meta.enabled) != shown) {
                if (meta == null) {
                    meta = new SpriteSheet.Cell(s.sourceCell(c), "");   // under the picture's own cell, as Sprite Lab keeps it
                    s.getCells().add(meta);
                }
                meta.enabled = shown;
                hid++;
            }
            if (!reset && !moves) continue;
            SpriteSheet.CellXf now = s.cellTransform(c), next = reset || now == null ? new SpriteSheet.CellXf() : now.copy();
            if (x != null) next.dx = x.floatValue();
            if (y != null) next.dy = y.floatValue();
            if (scale != null) next.scale = scale.floatValue();
            if (turn != null) next.rot = turn.floatValue();
            if (now == null ? next.isIdentity() : now.dx == next.dx && now.dy == next.dy && now.scale == next.scale && now.rot == next.rot) continue;
            s.setCellTransform(c, next.isIdentity() ? null : next);
            moved++;
        }
        if (hid + moved == 0) return ActionResult.unchanged("Those cells of “" + s.getName() + "” are already like that. Nothing changed.");
        List<String> said = new ArrayList<>();
        if (hid > 0) said.add((shown ? "showed " : "hid ") + count(hid));
        if (moved > 0) said.add((moves ? "moved the drawing in " : "put back ") + count(moved));
        String t = String.join(" and ", said);
        return ActionResult.changed(Character.toUpperCase(t.charAt(0)) + t.substring(1) + " on “" + s.getName() + "”.", Collections.singletonList(s.getId()));
    }

    private static String count(int n) { return n + (n == 1 ? " cell" : " cells"); }
}
